package com.example.opencvmobile

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.core.content.ContextCompat
import java.nio.ByteBuffer
import java.util.concurrent.Executors

class MainActivity : ComponentActivity() {

    companion object {
        init {
            System.loadLibrary("nativebw")
        }
    }

    // OpenCV Mobile (nihui) JNI entry point: grayscale an RGBA frame in place.
    private external fun toGrayRgba(rgba: ByteBuffer, width: Int, height: Int, rowStride: Int)

    private val cameraExecutor = Executors.newSingleThreadExecutor()
    private var frameBitmap by mutableStateOf<ImageBitmap?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                var hasPermission by remember {
                    mutableStateOf(
                        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
                            PackageManager.PERMISSION_GRANTED
                    )
                }
                val launcher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestPermission()
                ) { granted -> hasPermission = granted }

                LaunchedEffect(Unit) {
                    if (!hasPermission) launcher.launch(Manifest.permission.CAMERA)
                }

                if (hasPermission) {
                    LaunchedEffect(Unit) { startCamera() }
                    frameBitmap?.let {
                        Image(
                            bitmap = it,
                            contentDescription = "B&W camera frame",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("Camera permission is required")
                        Button(onClick = { launcher.launch(Manifest.permission.CAMERA) }) {
                            Text("Grant permission")
                        }
                    }
                }
            }
        }
    }

    private fun startCamera() {
        val providerFuture = ProcessCameraProvider.getInstance(this)
        providerFuture.addListener({
            val provider = providerFuture.get()
            val analysis = ImageAnalysis.Builder()
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()

            var buffer: ByteBuffer? = null
            var bitmap: Bitmap? = null

            analysis.setAnalyzer(cameraExecutor) { image ->
                try {
                    val plane = image.planes[0]
                    val w = image.width
                    val h = image.height
                    val stride = plane.rowStride

                    if (buffer == null || buffer!!.capacity() < stride * h) {
                        buffer = ByteBuffer.allocateDirect(stride * h)
                    }
                    buffer!!.clear()
                    buffer!!.put(plane.buffer)

                    buffer!!.clear()
                    toGrayRgba(buffer!!, w, h, stride)

                    buffer!!.clear()
                    if (bitmap == null || bitmap!!.width != w || bitmap!!.height != h) {
                        bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    }
                    bitmap!!.copyPixelsFromBuffer(buffer!!)

                    val rotation = image.imageInfo.rotationDegrees
                    frameBitmap = if (rotation != 0) {
                        val m = Matrix().apply { postRotate(rotation.toFloat()) }
                        Bitmap.createBitmap(bitmap!!, 0, 0, w, h, m, false).asImageBitmap()
                    } else {
                        bitmap!!.asImageBitmap()
                    }
                } finally {
                    image.close()
                }
            }

            provider.unbindAll()
            provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, analysis)
        }, ContextCompat.getMainExecutor(this))
    }
}
