"""
SafePocket - One-Click ML Pipeline Runner

This script runs the entire pipeline:
1. Generate synthetic data
2. Train RandomForest model
3. Convert to TensorFlow Lite
4. Copy to Android resources
"""

import subprocess
import sys
from pathlib import Path
import shutil

SCRIPT_DIR = Path(__file__).parent
ANDROID_ML_PATH = SCRIPT_DIR.parent / "app" / "src" / "main" / "res" / "raw"


def run_command(cmd, description):
    """Run Python command and report status"""
    print(f"\n{'='*60}")
    print(f"▶️  {description}")
    print(f"{'='*60}")
    try:
        result = subprocess.run(cmd, check=True, text=True)
        print(f"✅ {description} - SUCCESS")
        return True
    except subprocess.CalledProcessError as e:
        print(f"❌ {description} - FAILED")
        print(f"Error: {e}")
        return False


def main():
    print("""
╔════════════════════════════════════════╗
║  SafePocket ML Pipeline - One Click    ║
║  Generate → Train → Convert → Deploy   ║
╚════════════════════════════════════════╝
    """)
    
    # Step 1: Generate data
    if not run_command(
        [sys.executable, str(SCRIPT_DIR / "generate_data.py")],
        "Step 1: Generate Synthetic Data"
    ):
        return
    
    # Step 2: Train model
    if not run_command(
        [sys.executable, str(SCRIPT_DIR / "train_model.py")],
        "Step 2: Train ML Model"
    ):
        return
    
    # Step 3: Convert to TFLite (optional, may fail if dependencies missing)
    print(f"\n{'='*60}")
    print("Step 3: Convert to TensorFlow Lite (Optional)")
    print(f"{'='*60}")
    result = run_command(
        [sys.executable, str(SCRIPT_DIR / "convert_to_tflite.py")],
        "Converting model to TFLite format"
    )
    
    if not result:
        print("\n⚠️  TFLite conversion skipped (TensorFlow not installed)")
        print("    You can install with: pip install tensorflow")
        print("    For now, SafePocket will use threshold-based detection")
    
    # Step 4: Summary
    print(f"\n{'='*60}")
    print("🎉 ML Pipeline Complete!")
    print(f"{'='*60}")
    print(f"""
Outputs created:
  ✅ data/synthetic_snatch_data.csv       (1000 synthetic samples)
  ✅ models/snatch_detector_rf.pkl        (Trained RandomForest)
  ✅ models/model_metadata.json           (Performance metrics)
  {'✅ models/snatch_detector_model.tflite (Android-ready)' if result else '⏭️  models/snatch_detector_model.tflite (skipped)'}

Next steps:
  1. Review model metrics: cat models/model_metadata.json
  2. Copy TFLite to Android (if created):
     cp models/snatch_detector_model.tflite ../app/src/main/res/raw/
  3. Build and test:
     cd ..
     ./gradlew build

For more info:
  - See ml/README.md for detailed pipeline documentation
  - See app/ for Android integration
    """)


if __name__ == "__main__":
    main()
