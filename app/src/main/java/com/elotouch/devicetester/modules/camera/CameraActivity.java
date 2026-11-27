package com.elotouch.devicetester.modules.camera;

import android.content.Intent;
import android.content.pm.PackageManager;

import com.elotouch.devicetester.core.BaseTestActivity;

/**
 * Camera module menu. Three entries:
 * <ol>
 *   <li>Open the device's Snapdragon camera app (system-level check).</li>
 *   <li>1D / 2D barcode scanning test page.</li>
 *   <li>Camera functions test page (preview, torch, resolution, focus, multi-camera).</li>
 * </ol>
 * This page itself uses no camera hardware, so it requests no permission.
 */
public class CameraActivity extends BaseTestActivity {

    /** Candidate package names of the Snapdragon camera app, tried in order. */
    static final String[] SNAPDRAGON_CAMERA_PACKAGES = {
            "org.codeaurora.snapcam",
            "com.qualcomm.snapcam",
    };

    @Override
    protected String title() {
        return "Camera 相机测试";
    }

    @Override
    protected void buildUi() {
        addSectionTitle("Snapdragon Camera / 骁龙相机");
        addInfo("Open the built-in Snapdragon camera app for a system-level capture check.\n"
                + "打开设备自带的骁龙相机应用，进行系统级拍照/录像检查。");
        addButton("Open Snapdragon Camera / 打开骁龙相机", this::openSnapdragonCamera);

        addSectionTitle("1D / 2D Barcode Scan / 一维码 · 二维码扫描");
        addInfo("Live decoding of 1D barcodes and 2D codes (QR, DataMatrix, PDF417, Aztec...).\n"
                + "实时识别一维条码与二维码（QR、DataMatrix、PDF417、Aztec 等）。");
        addButton("Open Barcode Scan Test / 打开扫码测试", () ->
                startActivity(new Intent(this, BarcodeScanActivity.class)));

        addSectionTitle("Camera Functions / 相机功能测试");
        addInfo("Front/back preview, flashlight, resolution, focus speed and multi-camera switching.\n"
                + "前后摄预览、闪光灯、分辨率、对焦速度与多摄像头切换。");
        addButton("Open Camera Functions Test / 打开相机功能测试", () ->
                startActivity(new Intent(this, CameraFunctionsActivity.class)));
    }

    private void openSnapdragonCamera() {
        PackageManager pm = getPackageManager();
        for (String pkg : SNAPDRAGON_CAMERA_PACKAGES) {
            Intent intent = pm.getLaunchIntentForPackage(pkg);
            if (intent != null) {
                startActivity(intent);
                return;
            }
        }
        toast("Snapdragon camera app not found 未找到骁龙相机应用");
    }
}
