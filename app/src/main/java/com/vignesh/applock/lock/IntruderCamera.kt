package com.vignesh.applock.lock

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.vignesh.applock.App
import com.vignesh.applock.R
import com.vignesh.applock.ui.IntrudersActivity
import java.io.File

/** Takes a silent front-camera photo of whoever types the wrong code. */
class IntruderCamera(private val activity: AppCompatActivity) {

    private var capture: ImageCapture? = null
    private var pendingPkg: String? = null
    private var binding = false

    companion object {
        fun dir(ctx: Context) = File(ctx.filesDir, "intruders").apply { mkdirs() }
    }

    private fun hasPermission() =
        ContextCompat.checkSelfPermission(activity, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    fun snap(pkg: String) {
        if (!hasPermission()) return
        val ic = capture
        if (ic != null) take(ic, pkg, retry = true) else { pendingPkg = pkg; bind() }
    }

    private fun bind() {
        if (binding) return
        binding = true
        val future = ProcessCameraProvider.getInstance(activity)
        future.addListener({
            try {
                val provider = future.get()
                val ic = ImageCapture.Builder()
                    .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                    .build()
                provider.unbindAll()
                provider.bindToLifecycle(activity, CameraSelector.DEFAULT_FRONT_CAMERA, ic)
                capture = ic
                pendingPkg?.let { p -> pendingPkg = null; take(ic, p, retry = true) }
            } catch (_: Exception) {
            } finally {
                binding = false
            }
        }, ContextCompat.getMainExecutor(activity))
    }

    private fun take(ic: ImageCapture, pkg: String, retry: Boolean) {
        val file = File(dir(activity), "${System.currentTimeMillis()}_$pkg.jpg")
        val opts = ImageCapture.OutputFileOptions.Builder(file).build()
        ic.takePicture(opts, ContextCompat.getMainExecutor(activity), object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                notifySaved(pkg)
            }

            override fun onError(exc: ImageCaptureException) {
                file.delete()
                if (retry) activity.window.decorView.postDelayed({ take(ic, pkg, retry = false) }, 600)
            }
        })
    }

    private fun notifySaved(pkg: String) {
        val ctx = activity.applicationContext
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val name = if (pkg == com.vignesh.applock.LockEngine.GUARD) "AppLock settings" else try {
            ctx.packageManager.getApplicationInfo(pkg, 0).loadLabel(ctx.packageManager).toString()
        } catch (e: Exception) { pkg }
        val pi = PendingIntent.getActivity(
            ctx, 7, Intent(ctx, IntrudersActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = NotificationCompat.Builder(ctx, App.CH_ALERTS)
            .setSmallIcon(R.drawable.ic_lock)
            .setContentTitle("Intruder alert")
            .setContentText("Someone typed a wrong code on $name. Photo saved.")
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        try { NotificationManagerCompat.from(ctx).notify(2002, n) } catch (_: SecurityException) { }
    }

    fun release() {
        try {
            if (capture != null) ProcessCameraProvider.getInstance(activity).get().unbindAll()
        } catch (_: Exception) { }
        capture = null
    }
}
