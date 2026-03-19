"""
SafePocket - Improved Synthetic Motion Data Generator

Generates a harder and more realistic binary dataset for theft detection.
Class 0: normal motion + hard negatives
Class 1: snatch-like events with varied dynamics
"""

from pathlib import Path

import numpy as np
import pandas as pd

# Configuration
NUM_NORMAL_SAMPLES = 2500
NUM_SNATCH_SAMPLES = 2500
WINDOW_SIZE = 20  # timesteps per sample
DT_SECONDS = 0.05  # 50 ms sampling interval
SEED = 42
OUTPUT_PATH = Path(__file__).parent / "data" / "synthetic_snatch_data.csv"

RNG = np.random.default_rng(SEED)


def _unit_vector() -> np.ndarray:
    vec = RNG.normal(0.0, 1.0, 3)
    norm = np.linalg.norm(vec)
    if norm < 1e-6:
        return np.array([1.0, 0.0, 0.0], dtype=np.float32)
    return (vec / norm).astype(np.float32)


def _create_base_profile(activity: str) -> tuple[np.ndarray, np.ndarray]:
    """Create baseline accelerometer and gyroscope motion for an activity profile."""
    t = np.arange(WINDOW_SIZE, dtype=np.float32) * DT_SECONDS

    if activity == "stationary":
        accel_amp, accel_noise = 0.12, 0.15
        gyro_amp, gyro_noise = 0.05, 0.06
        freq = 0.8
    elif activity == "walk":
        accel_amp, accel_noise = 1.0, 0.35
        gyro_amp, gyro_noise = 0.55, 0.22
        freq = 2.0
    elif activity == "run":
        accel_amp, accel_noise = 2.1, 0.60
        gyro_amp, gyro_noise = 1.2, 0.35
        freq = 3.1
    elif activity == "commute":
        accel_amp, accel_noise = 0.55, 0.28
        gyro_amp, gyro_noise = 0.35, 0.20
        freq = 1.2
    else:  # phone_interaction
        accel_amp, accel_noise = 0.85, 0.42
        gyro_amp, gyro_noise = 0.95, 0.33
        freq = 2.6

    phase = RNG.uniform(0.0, 2.0 * np.pi, size=3)

    ax = accel_amp * np.sin(2.0 * np.pi * freq * t + phase[0]) + RNG.normal(
        0.0, accel_noise, WINDOW_SIZE
    )
    ay = accel_amp * np.cos(2.0 * np.pi * (freq * 0.9) * t + phase[1]) + RNG.normal(
        0.0, accel_noise, WINDOW_SIZE
    )

    # Keep gravity component on z for realism.
    az = 9.81 + 0.35 * accel_amp * np.sin(2.0 * np.pi * (freq * 0.5) * t + phase[2]) + RNG.normal(
        0.0, accel_noise * 0.8, WINDOW_SIZE
    )

    gx = gyro_amp * np.sin(2.0 * np.pi * (freq * 0.6) * t + phase[1]) + RNG.normal(
        0.0, gyro_noise, WINDOW_SIZE
    )
    gy = gyro_amp * np.cos(2.0 * np.pi * (freq * 0.7) * t + phase[2]) + RNG.normal(
        0.0, gyro_noise, WINDOW_SIZE
    )
    gz = gyro_amp * np.sin(2.0 * np.pi * (freq * 0.4) * t + phase[0]) + RNG.normal(
        0.0, gyro_noise, WINDOW_SIZE
    )

    accel = np.column_stack([ax, ay, az]).astype(np.float32)
    gyro = np.column_stack([gx, gy, gz]).astype(np.float32)

    # Sensor bias drift
    accel += RNG.normal(0.0, 0.03, size=(1, 3)).astype(np.float32)
    gyro += RNG.normal(0.0, 0.02, size=(1, 3)).astype(np.float32)

    return accel, gyro


def _inject_event(
    accel: np.ndarray,
    gyro: np.ndarray,
    accel_peak: float,
    gyro_peak: float,
    center_idx: int,
    duration: int,
) -> None:
    """Inject a directional impulse with short decay into accel and gyro streams."""
    accel_dir = _unit_vector()
    gyro_dir = _unit_vector()

    base_kernel = np.array([1.0, 0.72, 0.45, 0.25], dtype=np.float32)
    kernel = base_kernel[: max(1, min(duration, len(base_kernel)))]

    for offset, scale in enumerate(kernel):
        idx = center_idx + offset
        if 0 <= idx < WINDOW_SIZE:
            accel[idx] += accel_dir * (accel_peak * scale)
            gyro[idx] += gyro_dir * (gyro_peak * scale)

    # Small pre-event anticipation and post-event residual motion
    if center_idx - 1 >= 0:
        accel[center_idx - 1] += accel_dir * (accel_peak * 0.18)
        gyro[center_idx - 1] += gyro_dir * (gyro_peak * 0.12)

    tail_idx = center_idx + len(kernel)
    if tail_idx < WINDOW_SIZE:
        accel[tail_idx] += accel_dir * (accel_peak * 0.2)
        gyro[tail_idx] += gyro_dir * (gyro_peak * 0.16)


def _clip_sensor_ranges(accel: np.ndarray, gyro: np.ndarray) -> tuple[np.ndarray, np.ndarray]:
    """Clip to plausible mobile sensor ranges."""
    accel[:, 0:2] = np.clip(accel[:, 0:2], -35.0, 35.0)
    accel[:, 2] = np.clip(accel[:, 2], -15.0, 45.0)
    gyro[:] = np.clip(gyro, -15.0, 15.0)
    return accel, gyro


def generate_normal_sample() -> np.ndarray:
    """
    Generate normal sample including hard negatives.

    Hard negatives intentionally include brisk non-theft motion so the classifier
    learns better separation from true snatch dynamics.
    """
    activity = RNG.choice(
        ["stationary", "walk", "run", "commute", "phone_interaction"],
        p=[0.16, 0.38, 0.12, 0.20, 0.14],
    )

    accel, gyro = _create_base_profile(activity)

    # Hard negative events (non-snatch abrupt motion) in a subset of normal samples.
    if RNG.random() < 0.35:
        idx = int(RNG.integers(4, WINDOW_SIZE - 4))
        _inject_event(
            accel,
            gyro,
            accel_peak=float(RNG.uniform(5.0, 13.0)),
            gyro_peak=float(RNG.uniform(1.2, 3.6)),
            center_idx=idx,
            duration=int(RNG.integers(1, 3)),
        )

    accel, gyro = _clip_sensor_ranges(accel, gyro)
    return np.hstack([accel, gyro]).astype(np.float32)


def generate_snatch_sample() -> np.ndarray:
    """Generate varied snatch samples with richer temporal patterns."""
    baseline = RNG.choice(
        ["walk", "run", "commute", "phone_interaction"], p=[0.40, 0.20, 0.25, 0.15]
    )
    accel, gyro = _create_base_profile(str(baseline))

    style = RNG.choice(["abrupt_grab", "twist_pull", "drive_by"], p=[0.45, 0.35, 0.20])
    idx = int(RNG.integers(4, WINDOW_SIZE - 5))

    if style == "abrupt_grab":
        _inject_event(
            accel,
            gyro,
            accel_peak=float(RNG.uniform(16.0, 28.0)),
            gyro_peak=float(RNG.uniform(4.5, 8.5)),
            center_idx=idx,
            duration=int(RNG.integers(1, 3)),
        )
    elif style == "twist_pull":
        _inject_event(
            accel,
            gyro,
            accel_peak=float(RNG.uniform(14.0, 24.0)),
            gyro_peak=float(RNG.uniform(6.0, 11.0)),
            center_idx=idx,
            duration=int(RNG.integers(2, 4)),
        )
    else:  # drive_by
        _inject_event(
            accel,
            gyro,
            accel_peak=float(RNG.uniform(12.0, 22.0)),
            gyro_peak=float(RNG.uniform(4.0, 8.0)),
            center_idx=idx,
            duration=int(RNG.integers(2, 4)),
        )
        second_idx = min(idx + int(RNG.integers(2, 4)), WINDOW_SIZE - 2)
        _inject_event(
            accel,
            gyro,
            accel_peak=float(RNG.uniform(10.0, 18.0)),
            gyro_peak=float(RNG.uniform(3.5, 7.0)),
            center_idx=second_idx,
            duration=2,
        )

    # Residual turbulence after snatch for realism.
    residual_start = min(idx + 1, WINDOW_SIZE - 1)
    accel[residual_start:] += RNG.normal(0.0, 1.0, size=accel[residual_start:].shape)
    gyro[residual_start:] += RNG.normal(0.0, 0.6, size=gyro[residual_start:].shape)

    accel, gyro = _clip_sensor_ranges(accel, gyro)
    return np.hstack([accel, gyro]).astype(np.float32)


def generate_dataset(
    num_normal: int = NUM_NORMAL_SAMPLES,
    num_snatch: int = NUM_SNATCH_SAMPLES,
) -> tuple[np.ndarray, np.ndarray]:
    """Generate a balanced but challenging dataset."""
    data = []
    labels = []

    print(f"Generating {num_normal} normal samples...")
    for i in range(num_normal):
        data.append(generate_normal_sample().flatten())
        labels.append(0)
        if (i + 1) % 250 == 0:
            print(f"  {i + 1}/{num_normal} normal samples created")

    print(f"Generating {num_snatch} snatch samples...")
    for i in range(num_snatch):
        data.append(generate_snatch_sample().flatten())
        labels.append(1)
        if (i + 1) % 250 == 0:
            print(f"  {i + 1}/{num_snatch} snatch samples created")

    X = np.array(data, dtype=np.float32)
    y = np.array(labels, dtype=np.int32)

    # Shuffle so class order does not leak into splits.
    perm = RNG.permutation(len(y))
    X = X[perm]
    y = y[perm]

    print("\nDataset shape:", X.shape)
    print("  Features per sample:", X.shape[1], f"(WINDOW_SIZE={WINDOW_SIZE} x 6 sensors)")
    print("  Normal samples:", int(np.sum(y == 0)))
    print("  Snatch samples:", int(np.sum(y == 1)))

    return X, y


def save_dataset(X: np.ndarray, y: np.ndarray, filepath: Path) -> pd.DataFrame:
    """Save dataset to CSV for training and inspection."""
    feature_names = [f"feature_{i}" for i in range(X.shape[1])]
    df = pd.DataFrame(X, columns=feature_names)
    df["label"] = y

    filepath.parent.mkdir(parents=True, exist_ok=True)
    df.to_csv(filepath, index=False)

    print(f"\nDataset saved to: {filepath}")
    print(f"  Rows: {len(df)}")
    print(f"  Columns: {len(df.columns)}")
    print(f"  File size: {filepath.stat().st_size / 1024:.2f} KB")

    return df


def print_dataset_stats(X: np.ndarray, y: np.ndarray) -> None:
    accel = X[:, : WINDOW_SIZE * 3]
    gyro = X[:, WINDOW_SIZE * 3 :]

    print("\nData statistics:")
    print(f"  Accel mean abs: {np.mean(np.abs(accel)):.3f}")
    print(f"  Gyro mean abs:  {np.mean(np.abs(gyro)):.3f}")

    snatch_accel_peak = np.max(np.abs(accel[y == 1]), axis=1)
    normal_accel_peak = np.max(np.abs(accel[y == 0]), axis=1)
    print(f"  Normal accel p95 peak: {np.percentile(normal_accel_peak, 95):.3f}")
    print(f"  Snatch accel p95 peak: {np.percentile(snatch_accel_peak, 95):.3f}")


if __name__ == "__main__":
    print("=" * 64)
    print("SafePocket: Improved Synthetic Motion Data Generator")
    print("=" * 64)

    X_data, y_data = generate_dataset()
    save_dataset(X_data, y_data, OUTPUT_PATH)
    print_dataset_stats(X_data, y_data)

    print("\nDataset generation complete.")
    print("Next step: python train_model.py")
