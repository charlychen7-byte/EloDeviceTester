package com.elotouch.devicetester.modules.camera;

import android.Manifest;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.camera.core.CameraSelector;
import androidx.camera.core.ImageAnalysis;
import androidx.camera.core.ImageProxy;
import androidx.camera.core.Preview;
import androidx.camera.lifecycle.ProcessCameraProvider;
import androidx.camera.view.PreviewView;
import androidx.core.content.ContextCompat;

import com.elotouch.devicetester.core.BaseTestActivity;
import com.google.common.util.concurrent.ListenableFuture;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.BinaryBitmap;
import com.google.zxing.DecodeHintType;
import com.google.zxing.MultiFormatReader;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.Result;
import com.google.zxing.common.HybridBinarizer;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 1D / 2D barcode scan test. Frames come from CameraX {@link ImageAnalysis};
 * the luminance (Y) plane is decoded with ZXing on a background thread, so the
 * UI thread never blocks. Decoding is pure Java and needs no Google Play Services.
 */
public class BarcodeScanActivity extends BaseTestActivity {

    /** Ignore the same code re-read within this window, so the result doesn't flicker. */
    private static final long DUPLICATE_WINDOW_MS = 1500;

    private PreviewView previewView;
    private TextView resultText;
    private Button toggleButton;
    private ProcessCameraProvider cameraProvider;
    private final ExecutorService analysisExecutor = Executors.newSingleThreadExecutor();
    private volatile boolean scanning = false;
    private int scanCount = 0;
    private String lastText = null;
    private long lastTextTime = 0;

    private static final Map<DecodeHintType, Object> HINTS = buildHints();

    @Override
    protected String title() {
        return "Barcode Scan 扫码测试";
    }

    @Override
    protected void buildUi() {
        previewView = new PreviewView(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(360));
        lp.topMargin = dp(8);
        previewView.setLayoutParams(lp);
        content.addView(previewView);

        toggleButton = addButton("Start Scan / 开始扫码", this::toggleScan);

        addSectionTitle("Result / 扫码结果");
        resultText = addInfo("Press Start Scan and point the camera at a barcode or QR code.\n"
                + "点击“开始扫码”，将摄像头对准条码或二维码。");

        requirePermission(Manifest.permission.CAMERA,
                this::startCamera,
                () -> {
                    resultText.setText("Permission restricted 权限受限：未授予相机权限。");
                    toggleButton.setEnabled(false);
                });
    }

    private void toggleScan() {
        if (scanning) {
            stopScan();
            return;
        }
        scanning = true;
        toggleButton.setText("Stop Scan / 停止扫码");
        resultText.setText("Scanning… 扫码中…");
    }

    private void stopScan() {
        scanning = false;
        toggleButton.setText("Start Scan / 开始扫码");
    }

    private void startCamera() {
        ListenableFuture<ProcessCameraProvider> future = ProcessCameraProvider.getInstance(this);
        future.addListener(() -> {
            try {
                cameraProvider = future.get();
                bind();
            } catch (Exception e) {
                resultText.setText("Camera init failed 相机初始化失败：" + e.getMessage());
            }
        }, ContextCompat.getMainExecutor(this));
    }

    private void bind() {
        if (cameraProvider == null) return;
        cameraProvider.unbindAll();

        Preview preview = new Preview.Builder().build();
        preview.setSurfaceProvider(previewView.getSurfaceProvider());

        ImageAnalysis analysis = new ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build();
        analysis.setAnalyzer(analysisExecutor, this::analyze);

        try {
            cameraProvider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis);
        } catch (Exception e) {
            resultText.setText("Back camera unavailable 后置摄像头不可用：" + e.getMessage());
        }
    }

    /** Runs on {@link #analysisExecutor}. */
    private void analyze(ImageProxy image) {
        try {
            if (!scanning) return;

            ImageProxy.PlaneProxy plane = image.getPlanes()[0];
            ByteBuffer buf = plane.getBuffer();
            int w = image.getWidth();
            int h = image.getHeight();
            int rowStride = plane.getRowStride();

            // Copy the Y plane into a packed array (drop any row padding).
            byte[] y = new byte[w * h];
            for (int row = 0; row < h; row++) {
                buf.position(row * rowStride);
                buf.get(y, row * w, w);
            }

            int rotation = image.getImageInfo().getRotationDegrees();
            int dw = w;
            int dh = h;
            if (rotation != 0) {
                y = rotate(y, w, h, rotation);
                if (rotation == 90 || rotation == 270) {
                    dw = h;
                    dh = w;
                }
            }

            PlanarYUVLuminanceSource source =
                    new PlanarYUVLuminanceSource(y, dw, dh, 0, 0, dw, dh, false);
            BinaryBitmap bitmap = new BinaryBitmap(new HybridBinarizer(source));
            Result result = new MultiFormatReader().decode(bitmap, HINTS);
            onCodeFound(result.getBarcodeFormat(), result.getText());
        } catch (Exception notFound) {
            // No code in this frame (ZXing throws NotFoundException) — keep scanning.
        } finally {
            image.close();
        }
    }

    private void onCodeFound(BarcodeFormat format, String text) {
        long now = System.currentTimeMillis();
        if (text.equals(lastText) && now - lastTextTime < DUPLICATE_WINDOW_MS) return;
        lastText = text;
        lastTextTime = now;
        scanCount++;
        final String kind = kindOf(format);
        final int count = scanCount;
        ui(() -> resultText.setText(String.format(
                "#%d  Type 类型: %s (%s)\nContent 内容:\n%s",
                count, format.name(), kind, text)));
    }

    private static String kindOf(BarcodeFormat format) {
        switch (format) {
            case QR_CODE:
            case DATA_MATRIX:
            case PDF_417:
            case AZTEC:
            case MAXICODE:
                return "2D 二维码";
            default:
                return "1D 一维码";
        }
    }

    /** Rotates a packed 8-bit plane clockwise by {@code degrees} (90/180/270). */
    private static byte[] rotate(byte[] src, int w, int h, int degrees) {
        byte[] dst = new byte[src.length];
        switch (degrees) {
            case 90:
                for (int y = 0; y < h; y++)
                    for (int x = 0; x < w; x++)
                        dst[x * h + (h - 1 - y)] = src[y * w + x];
                break;
            case 270:
                for (int y = 0; y < h; y++)
                    for (int x = 0; x < w; x++)
                        dst[(w - 1 - x) * h + y] = src[y * w + x];
                break;
            case 180:
                for (int y = 0; y < h; y++)
                    for (int x = 0; x < w; x++)
                        dst[(h - 1 - y) * w + (w - 1 - x)] = src[y * w + x];
                break;
            default:
                return src;
        }
        return dst;
    }

    private static Map<DecodeHintType, Object> buildHints() {
        Map<DecodeHintType, Object> hints = new EnumMap<>(DecodeHintType.class);
        hints.put(DecodeHintType.TRY_HARDER, Boolean.TRUE);
        // All 1D and 2D formats ZXing supports.
        List<BarcodeFormat> formats = new ArrayList<>();
        for (BarcodeFormat f : BarcodeFormat.values()) formats.add(f);
        hints.put(DecodeHintType.POSSIBLE_FORMATS, formats);
        return hints;
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Re-bind after returning from pause (onStopTests unbinds the camera).
        if (cameraProvider != null) bind();
    }

    @Override
    protected void onStopTests() {
        stopScan();
        if (cameraProvider != null) cameraProvider.unbindAll();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        analysisExecutor.shutdownNow();
    }
}
