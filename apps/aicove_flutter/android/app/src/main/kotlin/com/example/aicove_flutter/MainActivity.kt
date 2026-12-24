package com.example.aicove_flutter

import android.content.Intent
import android.net.Uri
import android.content.ActivityNotFoundException
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import java.io.File
import androidx.core.content.FileProvider
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel

class MainActivity : FlutterActivity() {
    private var keepAliveChannel: MethodChannel? = null
    private var displayRateChannel: MethodChannel? = null
    private var pendingPetAssetPickResult: MethodChannel.Result? = null
    companion object {
        private const val PET_ASSET_PICK_REQUEST = 7301
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val params = window.attributes
            params.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            window.attributes = params
        }
    }

    private fun applyHighRefreshRate(enabled: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        @Suppress("DEPRECATION")
        val currentDisplay = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            display
        } else {
            windowManager.defaultDisplay
        }
        val highestMode = currentDisplay?.supportedModes?.maxByOrNull { it.refreshRate }
            ?: return
        if (highestMode.refreshRate <= 65f) return

        val targetModeId = if (enabled) highestMode.modeId else 0
        val params = window.attributes
        if (params.preferredDisplayModeId != targetModeId) {
            params.preferredDisplayModeId = targetModeId
            window.attributes = params
        }
    }
    private fun attachPetOverlayChannel(flutterEngine: FlutterEngine) {
        MethodChannel(
        flutterEngine.dartExecutor.binaryMessenger,
        "aicove/pet_overlay"
    ).setMethodCallHandler { call, result ->
        when (call.method) {
            "hasPermission" -> {
                result.success(
                    Build.VERSION.SDK_INT < Build.VERSION_CODES.M ||
                        Settings.canDrawOverlays(this)
                )
            }

            "requestPermission" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
                    !Settings.canDrawOverlays(this)
                ) {
                    val intent = Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")
                    )
                    startActivity(intent)
                }
                result.success(null)
            }

            "start" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
                    !Settings.canDrawOverlays(this)
                ) {
                    result.error(
                        "overlay_permission_required",
                        "請先允許 AIcove 顯示在其他應用程式上層",
                        null
                    )
                } else {
                    val intent = Intent(this, PetOverlayService::class.java)
                        .setAction(PetOverlayService.ACTION_START)

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        startForegroundService(intent)
                    } else {
                        startService(intent)
                    }
                    result.success(null)
                }
            }

            "stop" -> {
                val intent = Intent(this, PetOverlayService::class.java)
                    .setAction(PetOverlayService.ACTION_STOP)
                startService(intent)
                result.success(null)
            }

            "getSize" -> {
                val widthDp = getSharedPreferences(
                    "bigfish_pet_settings",
                    MODE_PRIVATE
                ).getInt("pet_width_dp", 140)

                result.success(widthDp)
            }

            "setSize" -> {
                val widthDp = call.argument<Int>("widthDp")
                    ?: return@setMethodCallHandler result.error(
                        "bad_args",
                        "缺少 widthDp",
                        null
                    )

                if (widthDp !in 40..280) {
                    return@setMethodCallHandler result.error(
                        "invalid_size",
                        "尺寸必須介於 40 到 280",
                        null
                    )
                }

                getSharedPreferences(
                    "bigfish_pet_settings",
                    MODE_PRIVATE
                ).edit()
                    .putInt("pet_width_dp", widthDp)
                    .apply()

                val intent = Intent(this, PetOverlayService::class.java)
                    .setAction(PetOverlayService.ACTION_RESIZE)
                    .putExtra(PetOverlayService.EXTRA_WIDTH_DP, widthDp)

                startService(intent)
                result.success(null)
            }
            "pickPetAssets" -> {
                if (pendingPetAssetPickResult != null) {
                    result.error("busy", "已有素材選取程序正在進行", null)
                } else {
                    pendingPetAssetPickResult = result

                    val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                        addCategory(Intent.CATEGORY_OPENABLE)
                        type = "image/*"
                        putExtra(Intent.EXTRA_MIME_TYPES, arrayOf(
                            "image/png",
                            "image/gif",
                            "image/webp"
                        ))
                        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                    }

                    try {
                        startActivityForResult(intent, PET_ASSET_PICK_REQUEST)
                    } catch (e: Exception) {
                        pendingPetAssetPickResult = null
                        result.error("picker_failed", "無法開啟檔案選擇器", null)
                    }
                }
            }

            else -> result.notImplemented()
        }
    }
}
    @Suppress("DEPRECATION")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode != PET_ASSET_PICK_REQUEST) return

        val pending = pendingPetAssetPickResult ?: return
        pendingPetAssetPickResult = null

        if (resultCode != RESULT_OK || data == null) {
            pending.success(emptyList<Map<String, Any>>())
            return
        }

        try {
            val selectedUris = mutableListOf<Uri>()
            val clipData = data.clipData

            if (clipData != null) {
                for (i in 0 until clipData.itemCount) {
                    selectedUris.add(clipData.getItemAt(i).uri)
                }
            } else {
                data.data?.let { selectedUris.add(it) }
            }

            val assetDir = File(filesDir, "pet_assets")
            if (!assetDir.exists()) assetDir.mkdirs()

            val savedAssets = mutableListOf<Map<String, Any>>()

            for (uri in selectedUris) {
                val mimeType = contentResolver.getType(uri) ?: continue
                val extension = when (mimeType.lowercase()) {
                    "image/png" -> "png"
                    "image/gif" -> "gif"
                    "image/webp" -> "webp"
                    else -> continue
                }

                val fileName = "${java.util.UUID.randomUUID()}.$extension"
                val outputFile = File(assetDir, fileName)

                try {
                    val input = contentResolver.openInputStream(uri) ?: continue
                    input.use { source ->
                        outputFile.outputStream().use { target ->
                            source.copyTo(target)
                        }
                    }

                    savedAssets.add(
                        mapOf(
                            "name" to fileName,
                            "path" to outputFile.absolutePath,
                            "mimeType" to mimeType,
                            "size" to outputFile.length()
                        )
                    )
                } catch (e: Exception) {
                    outputFile.delete()
                }
            }

            pending.success(savedAssets)
        } catch (e: Exception) {
            pending.error("import_failed", "素材匯入失敗", null)
        }
    }

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        attachPetOverlayChannel(flutterEngine)

        displayRateChannel = MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "aicove/display_rate")
            .apply {
                setMethodCallHandler { call, result ->
                    if (call.method != "setHighRefreshRate") {
                        return@setMethodCallHandler result.notImplemented()
                    }
                    val enabled = call.argument<Boolean>("enabled")
                        ?: return@setMethodCallHandler result.error("bad_args", "enabled", null)
                    applyHighRefreshRate(enabled)
                    result.success(null)
                }
            }

        // 只读自身构建/运行身份，无导出组件、无新系统权限。
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "com.example.aicove_flutter/diagnostic_identity")
            .setMethodCallHandler { call, result ->
                if (call.method == "read") {
                    result.success(mapOf(
                        "buildId" to BuildConfig.DIAGNOSTIC_BUILD_ID,
                        "buildType" to BuildConfig.BUILD_TYPE,
                        "versionName" to BuildConfig.VERSION_NAME,
                        "versionCode" to BuildConfig.VERSION_CODE,
                        "deviceModel" to Build.MODEL,
                        "androidApi" to Build.VERSION.SDK_INT,
                        "identityScope" to "android_source_snapshot_no_hot_reload"
                    ))
                } else if (call.method == "publishAccessToken") {
                    DiagnosticTokenProvider.token = call.arguments as? String
                    result.success(null)
                } else result.notImplemented()
            }

        // 设备显示名：系统“关于手机”里的设备名，读不到时用厂商+型号；无需权限。
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "aicove/device_name")
            .setMethodCallHandler { call, result ->
                if (call.method != "read") return@setMethodCallHandler result.notImplemented()
                val named = Settings.Global.getString(contentResolver, "device_name")
                result.success(
                    named?.takeIf { it.isNotBlank() }
                        ?: "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}"
                )
            }

        // 空间文件用系统默认应用查看；路径只来自应用缓存里的副本。
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, "aicove/open_file")
            .setMethodCallHandler { call, result ->
                if (call.method != "open") return@setMethodCallHandler result.notImplemented()
                val path = call.argument<String>("path")
                    ?: return@setMethodCallHandler result.error("bad_args", "path", null)
                val uri = FileProvider.getUriForFile(this, "$packageName.workspace_files", File(path))
                val intent = Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uri, call.argument<String>("mime") ?: "*/*")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                try {
                    startActivity(intent)
                    result.success(true)
                } catch (e: ActivityNotFoundException) {
                    result.success(false)
                }
            }

        val channel = KeepAliveConfig.createChannel(this, flutterEngine.dartExecutor.binaryMessenger)
        keepAliveChannel = channel
        ProactiveAlarmScheduler.attachMainChannel(applicationContext, channel)
    }

    override fun cleanUpFlutterEngine(flutterEngine: FlutterEngine) {
        keepAliveChannel?.let { channel ->
            ProactiveAlarmScheduler.detachMainChannel(applicationContext, channel)
            channel.setMethodCallHandler(null)
        }
        keepAliveChannel = null
        displayRateChannel?.setMethodCallHandler(null)
        displayRateChannel = null
        applyHighRefreshRate(false)
        super.cleanUpFlutterEngine(flutterEngine)
    }
}
