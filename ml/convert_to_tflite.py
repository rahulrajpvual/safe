"""
SafePocket - Convert to TensorFlow Lite

Converts trained RandomForest model to TensorFlow Lite format
for on-device Android inference.
"""

import numpy as np
import pickle
from pathlib import Path
import json

try:
    import tensorflow as tf
    from sklearn2onnx import convert_sklearn
    from skl2onnx.common.data_types import FloatTensorType
    import onnx
except ImportError:
    print("⚠️  Required packages not installed.")
    print("Install with: pip install tensorflow scikit-learn onnx skl2onnx")
    exit(1)

# Configuration
MODEL_PATH = Path(__file__).parent / "models" / "snatch_detector_rf.pkl"
OUTPUT_PATH = Path(__file__).parent / "models" / "snatch_detector_model.tflite"
ONNX_PATH = Path(__file__).parent / "models" / "snatch_detector_model.onnx"


def load_trained_model(filepath):
    """Load pickled RandomForest model"""
    print(f"Loading trained model from {filepath}...")
    with open(filepath, "rb") as f:
        model = pickle.load(f)
    print(f"✅ Loaded RandomForestClassifier with {model.n_estimators} trees")
    return model


def convert_to_onnx(model, X_sample, onnx_path):
    """
    Convert RandomForest to ONNX format
    (intermediate step before TFLite)
    """
    print("\nConverting to ONNX format...")
    
    # Define input type
    initial_type = [("float_input", FloatTensorType([None, X_sample.shape[1]]))]
    
    # Convert
    onnx_model = convert_sklearn(model, initial_types=initial_type)
    
    # Save
    onnx_path.parent.mkdir(parents=True, exist_ok=True)
    with open(onnx_path, "wb") as f:
        f.write(onnx_model.SerializeToString())
    
    print(f"✅ ONNX model saved: {onnx_path}")
    print(f"   Size: {onnx_path.stat().st_size / 1024:.2f} KB")


def convert_to_tflite_via_keras(model, X_sample, tflite_path):
    """
    Convert RandomForest to TensorFlow Lite
    
    Strategy:
    1. Create a simple Keras wrapper
    2. Convert to SavedModel
    3. Export to TensorFlow Lite
    """
    print("\nConverting to TensorFlow Lite...")
    
    # Create Keras wrapper
    class RFWrapper(tf.Module):
        def __init__(self, model):
            super().__init__()
            self.model = model
        
        @tf.function(input_signature=[
            tf.TensorSpec(shape=[None, X_sample.shape[1]], dtype=tf.float32)
        ])
        def __call__(self, x):
            # Convert to numpy, predict, return tensor
            predictions = self.model.predict_proba(x.numpy())
            return tf.convert_to_tensor(predictions, dtype=tf.float32)
    
    # Wrap model
    rf_wrapper = RFWrapper(model)
    
    # Convert to TensorFlow Lite
    converter = tf.lite.TFLiteConverter.from_concrete_functions([
        rf_wrapper.__call__.get_concrete_function(
            tf.TensorSpec(shape=[None, X_sample.shape[1]], dtype=tf.float32)
        )
    ])
    
    converter.target_spec.supported_ops = [
        tf.lite.OpsSet.TFLITE_BUILTINS,
    ]
    converter.optimizations = [tf.lite.Optimize.DEFAULT]
    
    tflite_model = converter.convert()
    
    # Save
    tflite_path.parent.mkdir(parents=True, exist_ok=True)
    with open(tflite_path, "wb") as f:
        f.write(tflite_model)
    
    print(f"✅ TensorFlow Lite model saved: {tflite_path}")
    print(f"   Size: {tflite_path.stat().st_size / 1024:.2f} KB")


def create_sample_data_for_testing():
    """Create sample input data for model testing"""
    print("\nCreating test data...")
    
    # Normal motion sample
    normal_sample = np.random.normal(1.0, 0.5, (1, 120)).astype(np.float32)
    
    # Snatch motion sample
    snatch_sample = np.random.normal(1.0, 0.5, (1, 120)).astype(np.float32)
    snatch_sample[0, :3] += np.random.uniform(15, 25, 3)
    
    return normal_sample, snatch_sample


def test_tflite_model(tflite_path, normal_sample, snatch_sample):
    """Test TensorFlow Lite model"""
    print("\nTesting TensorFlow Lite model...")
    
    # Load interpreter
    interpreter = tf.lite.Interpreter(model_path=str(tflite_path))
    interpreter.allocate_tensors()
    
    input_details = interpreter.get_input_details()
    output_details = interpreter.get_output_details()
    
    print(f"Input shape: {input_details[0]['shape']}")
    print(f"Output shape: {output_details[0]['shape']}")
    
    # Test normal motion
    interpreter.set_tensor(input_details[0]['index'], normal_sample)
    interpreter.invoke()
    normal_pred = interpreter.get_tensor(output_details[0]['index'])
    print(f"\nNormal motion prediction: {normal_pred[0]}")
    print(f"  Normal class confidence: {normal_pred[0][0]:.4f}")
    print(f"  Snatch class confidence: {normal_pred[0][1]:.4f}")
    
    # Test snatch motion
    interpreter.set_tensor(input_details[0]['index'], snatch_sample)
    interpreter.invoke()
    snatch_pred = interpreter.get_tensor(output_details[0]['index'])
    print(f"\nSnatch motion prediction: {snatch_pred[0]}")
    print(f"  Normal class confidence: {snatch_pred[0][0]:.4f}")
    print(f"  Snatch class confidence: {snatch_pred[0][1]:.4f}")


def print_integration_guide(tflite_path):
    """Print guide for Android integration"""
    print("\n" + "=" * 60)
    print("📱 Android Integration Steps")
    print("=" * 60)
    print(f"""
1. Copy model file to Android resources:
   Source: {tflite_path}
   Target: app/src/main/res/raw/snatch_detector_model.tflite

2. Update build.gradle.kts to include TensorFlow Lite:
   dependencies {{
       implementation("org.tensorflow:tensorflow-lite:2.13.0")
   }}

3. Update MotionDetector.kt:
   
   import org.tensorflow.lite.Interpreter
   
   class MotionDetector(...) {{
       private lateinit var tfliteInterpreter: Interpreter
       
       fun initializeMLModel(context: Context) {{
           val modelBuffer = loadModelFile(context)
           tfliteInterpreter = Interpreter(modelBuffer)
       }}
       
       fun predictSnatch(accel: FloatArray, gyro: FloatArray): Float {{
           val input = FloatArray(120) // Flattened 20*6 features
           // Fill input with sensor data...
           
           val output = Array(1) {{ FloatArray(2) }} // 2 classes
           tfliteInterpreter.run(arrayOf(input), output)
           
           return output[0][1]  // Return snatch confidence (0-1)
       }}
   }}

4. Use confidence threshold:
   if (snatchConfidence > 0.90) {{
       triggerAlert()  // High confidence snatch detected
   }}

5. Rebuild and test:
   ./gradlew build
   ./gradlew installDebug
    """)


if __name__ == "__main__":
    print("=" * 60)
    print("SafePocket: Model Conversion to TensorFlow Lite")
    print("=" * 60)
    
    # Load model
    model = load_trained_model(MODEL_PATH)
    
    # Create sample data for conversion
    normal_sample, snatch_sample = create_sample_data_for_testing()
    
    # Convert to ONNX (optional, for debugging)
    # convert_to_onnx(model, normal_sample, ONNX_PATH)
    
    # Convert to TFLite
    try:
        convert_to_tflite_via_keras(model, normal_sample, OUTPUT_PATH)
        
        # Test the model
        test_tflite_model(OUTPUT_PATH, normal_sample, snatch_sample)
        
        # Print integration guide
        print_integration_guide(OUTPUT_PATH)
        
        print("\n✨ Conversion complete! Ready for Android integration.")
    except Exception as e:
        print(f"\n⚠️  Conversion error: {e}")
        print("\nAlternative: Use the Python pickle model directly in Android via:")
        print("  - ONNX Runtime for Android")
        print("  - Or keep threshold-based detection for now")
        print("  - ML integration can be done post-hackathon")
