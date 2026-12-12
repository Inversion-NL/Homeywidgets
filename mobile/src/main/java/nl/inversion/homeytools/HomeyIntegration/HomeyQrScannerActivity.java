package nl.inversion.homeytools.HomeyIntegration;

import android.content.Intent;
import android.os.Bundle;
import android.view.WindowManager;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.camera.core.CameraSelector;
import androidx.camera.mlkit.vision.MlKitAnalyzer;
import androidx.camera.view.CameraController;
import androidx.camera.view.LifecycleCameraController;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;

import com.google.mlkit.vision.barcode.BarcodeScanner;
import com.google.mlkit.vision.barcode.BarcodeScannerOptions;
import com.google.mlkit.vision.barcode.BarcodeScanning;
import com.google.mlkit.vision.barcode.common.Barcode;

import java.util.Collections;
import java.util.List;

import nl.inversion.homeytools.R;
import nl.inversion.homeytools.Utils.WindowInsetsUtil;

/** Scans one QR on-device without retaining or transmitting camera frames. */
public final class HomeyQrScannerActivity extends AppCompatActivity {
    /** Private Activity result extra containing the scanned owner QR. */
    public static final String CODE = "pairing_code";
    private BarcodeScanner scanner;
    private LifecycleCameraController camera;
    private boolean delivered;

    /** Binds analysis and preview to the scanner's lifecycle. */
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        setTitle(R.string.homey_pair_scan);
        PreviewView view = new PreviewView(this);
        setContentView(view);
        WindowInsetsUtil.applySystemBarInsets(this);
        scanner = BarcodeScanning.getClient(new BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE).build());
        camera = new LifecycleCameraController(this);
        camera.setCameraSelector(CameraSelector.DEFAULT_BACK_CAMERA);
        camera.setEnabledUseCases(CameraController.IMAGE_ANALYSIS);
        camera.setImageAnalysisAnalyzer(ContextCompat.getMainExecutor(this),
                new MlKitAnalyzer(Collections.singletonList(scanner),
                        androidx.camera.core.ImageAnalysis.COORDINATE_SYSTEM_ORIGINAL, ContextCompat.getMainExecutor(this),
                        this::onAnalysis));
        try {
            view.setController(camera);
            camera.bindToLifecycle(this);
            camera.getInitializationFuture().addListener(() -> {
                try {
                    camera.getInitializationFuture().get();
                    if (!camera.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)) cameraUnavailable();
                } catch (Exception unavailable) {
                    cameraUnavailable();
                }
            }, ContextCompat.getMainExecutor(this));
        } catch (RuntimeException unavailable) {
            cameraUnavailable();
        }
    }

    /** Returns the first decoded string to the calling Activity for protocol validation. */
    private void onAnalysis(MlKitAnalyzer.Result result) {
        if (delivered || isFinishing()) return;
        List<Barcode> codes = result.getValue(scanner);
        if (codes == null || codes.isEmpty()) return;
        String raw = codes.get(0).getRawValue();
        if (raw == null) return;
        delivered = true;
        setResult(RESULT_OK, new Intent().putExtra(CODE, raw));
        finish();
    }

    /** Reports unavailable camera hardware or permission without exposing scanner data. */
    private void cameraUnavailable() {
        if (isFinishing() || isDestroyed()) return;
        Toast.makeText(this, R.string.homey_pair_camera_unavailable, Toast.LENGTH_LONG).show();
        finish();
    }

    /** Stops analysis and closes the local barcode detector. */
    @Override
    protected void onDestroy() {
        if (camera != null) {
            camera.clearImageAnalysisAnalyzer();
            camera.unbind();
        }
        if (scanner != null) scanner.close();
        super.onDestroy();
    }
}
