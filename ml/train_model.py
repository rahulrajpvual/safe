"""
SafePocket - Improved ML Training Pipeline

Trains multiple tree-based candidate models, selects the best via
cross-validated ROC-AUC, evaluates on holdout test set, and exports
model + metadata for mobile deployment.
"""

from pathlib import Path
import json
import pickle

import numpy as np
import pandas as pd
from sklearn.ensemble import ExtraTreesClassifier, RandomForestClassifier
from sklearn.metrics import (
    average_precision_score,
    classification_report,
    confusion_matrix,
    roc_auc_score,
    roc_curve,
)
from sklearn.model_selection import StratifiedKFold, cross_val_score, train_test_split

# Configuration
DATA_PATH = Path(__file__).parent / "data" / "synthetic_snatch_data.csv"
MODEL_PATH = Path(__file__).parent / "models" / "snatch_detector_rf.pkl"
METADATA_PATH = Path(__file__).parent / "models" / "model_metadata.json"
TEST_SIZE = 0.2
RANDOM_STATE = 42


def load_dataset(filepath: Path) -> tuple[np.ndarray, np.ndarray]:
    """Load training dataset from CSV."""
    print(f"Loading dataset from {filepath}...")
    if not filepath.exists():
        raise FileNotFoundError(f"Dataset not found: {filepath}")

    df = pd.read_csv(filepath)
    X = df.drop("label", axis=1).values.astype(np.float32)
    y = df["label"].values.astype(np.int32)

    print(f"  Loaded {len(df)} samples")
    print(f"  Features: {X.shape[1]}")
    print(f"  Normal: {int(np.sum(y == 0))}, Snatch: {int(np.sum(y == 1))}")
    return X, y


def build_candidate_models() -> dict[str, object]:
    """Define candidate models for selection."""
    return {
        "rf_balanced_depth14": RandomForestClassifier(
            n_estimators=320,
            max_depth=14,
            min_samples_split=4,
            min_samples_leaf=2,
            max_features="sqrt",
            class_weight="balanced_subsample",
            random_state=RANDOM_STATE,
            n_jobs=-1,
        ),
        "rf_wide": RandomForestClassifier(
            n_estimators=450,
            max_depth=None,
            min_samples_split=4,
            min_samples_leaf=1,
            max_features="sqrt",
            class_weight="balanced_subsample",
            random_state=RANDOM_STATE,
            n_jobs=-1,
        ),
        "extra_trees_balanced": ExtraTreesClassifier(
            n_estimators=420,
            max_depth=None,
            min_samples_split=4,
            min_samples_leaf=1,
            max_features="sqrt",
            class_weight="balanced",
            random_state=RANDOM_STATE,
            n_jobs=-1,
        ),
    }


def select_and_train_model(
    X_train: np.ndarray, y_train: np.ndarray
) -> tuple[str, object, dict[str, dict[str, float]]]:
    """Select best model by 5-fold ROC-AUC and train it on full train split."""
    print("\n" + "=" * 64)
    print("Model selection with cross-validation")
    print("=" * 64)

    cv = StratifiedKFold(n_splits=5, shuffle=True, random_state=RANDOM_STATE)
    candidates = build_candidate_models()
    cv_results: dict[str, dict[str, float]] = {}

    best_name = ""
    best_score = -1.0

    for name, model in candidates.items():
        scores = cross_val_score(model, X_train, y_train, cv=cv, scoring="roc_auc", n_jobs=-1)
        mean_score = float(np.mean(scores))
        std_score = float(np.std(scores))
        cv_results[name] = {
            "cv_roc_auc_mean": mean_score,
            "cv_roc_auc_std": std_score,
        }
        print(f"  {name}: ROC-AUC {mean_score:.4f} +/- {std_score:.4f}")

        if mean_score > best_score:
            best_score = mean_score
            best_name = name

    if not best_name:
        raise RuntimeError("No candidate model selected.")

    print(f"\nSelected model: {best_name} (cv ROC-AUC={best_score:.4f})")
    best_model = candidates[best_name]
    best_model.fit(X_train, y_train)
    return best_name, best_model, cv_results


def evaluate_model(
    model: object,
    X_train: np.ndarray,
    X_test: np.ndarray,
    y_train: np.ndarray,
    y_test: np.ndarray,
) -> dict[str, object]:
    """Evaluate selected model and derive optimal threshold from ROC curve."""
    print("\n" + "=" * 64)
    print("Holdout evaluation")
    print("=" * 64)

    train_proba = model.predict_proba(X_train)[:, 1]
    test_proba = model.predict_proba(X_test)[:, 1]

    train_pred_default = (train_proba >= 0.5).astype(np.int32)
    test_pred_default = (test_proba >= 0.5).astype(np.int32)

    train_acc = float(np.mean(train_pred_default == y_train))
    test_acc = float(np.mean(test_pred_default == y_test))
    roc_auc = float(roc_auc_score(y_test, test_proba))
    pr_auc = float(average_precision_score(y_test, test_proba))

    fpr, tpr, thresholds = roc_curve(y_test, test_proba)
    youden_j = tpr - fpr
    best_idx = int(np.argmax(youden_j))
    best_threshold = float(thresholds[best_idx])

    test_pred_opt = (test_proba >= best_threshold).astype(np.int32)
    test_acc_opt = float(np.mean(test_pred_opt == y_test))

    cm_default = confusion_matrix(y_test, test_pred_default)
    cm_opt = confusion_matrix(y_test, test_pred_opt)

    print(f"Training accuracy (0.5 threshold): {train_acc:.4f}")
    print(f"Test accuracy (0.5 threshold):     {test_acc:.4f}")
    print(f"Test ROC-AUC:                      {roc_auc:.4f}")
    print(f"Test PR-AUC:                       {pr_auc:.4f}")
    print(f"Best threshold (Youden J):         {best_threshold:.4f}")
    print(f"Test accuracy (best threshold):    {test_acc_opt:.4f}")

    print("\nClassification report (best threshold):")
    print(classification_report(y_test, test_pred_opt, target_names=["Normal", "Snatch"], digits=4))

    print("Confusion matrix (default threshold):")
    print(f"  TN={cm_default[0, 0]} FP={cm_default[0, 1]}")
    print(f"  FN={cm_default[1, 0]} TP={cm_default[1, 1]}")

    print("Confusion matrix (best threshold):")
    print(f"  TN={cm_opt[0, 0]} FP={cm_opt[0, 1]}")
    print(f"  FN={cm_opt[1, 0]} TP={cm_opt[1, 1]}")

    importances = model.feature_importances_
    top_indices = np.argsort(importances)[-12:][::-1]
    top_features = [{"feature_index": int(i), "importance": float(importances[i])} for i in top_indices]

    return {
        "train_accuracy_default_threshold": train_acc,
        "test_accuracy_default_threshold": test_acc,
        "test_accuracy_best_threshold": test_acc_opt,
        "roc_auc": roc_auc,
        "pr_auc": pr_auc,
        "best_threshold": best_threshold,
        "n_samples_train": int(len(X_train)),
        "n_samples_test": int(len(X_test)),
        "confusion_matrix_default": cm_default.tolist(),
        "confusion_matrix_best_threshold": cm_opt.tolist(),
        "top_features": top_features,
    }


def save_model(model: object, filepath: Path) -> None:
    filepath.parent.mkdir(parents=True, exist_ok=True)
    with open(filepath, "wb") as handle:
        pickle.dump(model, handle)
    print(f"\nModel saved to: {filepath}")
    print(f"Model size: {filepath.stat().st_size / 1024:.2f} KB")


def save_metadata(
    filepath: Path,
    selected_model: str,
    cv_results: dict[str, dict[str, float]],
    metrics: dict[str, object],
    n_features: int,
) -> None:
    metadata = {
        "model_type": selected_model,
        "input_features": int(n_features),
        "output_classes": 2,
        "class_names": ["Normal", "Snatch"],
        "cross_validation": cv_results,
        "metrics": metrics,
        "training_date": pd.Timestamp.now().isoformat(),
        "notes": "Selected by 5-fold ROC-AUC from multiple tree models.",
    }

    with open(filepath, "w", encoding="utf-8") as handle:
        json.dump(metadata, handle, indent=2)

    print(f"Metadata saved to: {filepath}")


def main() -> None:
    print("=" * 64)
    print("SafePocket: Improved ML Model Training")
    print("=" * 64)

    X, y = load_dataset(DATA_PATH)

    X_train, X_test, y_train, y_test = train_test_split(
        X,
        y,
        test_size=TEST_SIZE,
        random_state=RANDOM_STATE,
        stratify=y,
    )

    print(f"\nTrain set: {len(X_train)} samples")
    print(f"Test set:  {len(X_test)} samples")

    selected_model_name, model, cv_results = select_and_train_model(X_train, y_train)
    metrics = evaluate_model(model, X_train, X_test, y_train, y_test)

    save_model(model, MODEL_PATH)
    save_metadata(METADATA_PATH, selected_model_name, cv_results, metrics, X.shape[1])

    print("\nTraining pipeline complete.")


if __name__ == "__main__":
    main()
