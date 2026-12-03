package com.gestaoicj.app.ui.scanner

import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.provider.Settings
import androidx.camera.core.Camera
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.outlined.FlashlightOff
import androidx.compose.material.icons.outlined.FlashlightOn
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors

@Composable
fun ScannerScreen(
    onBarcodeDetected: (codigo: String) -> Unit,
    onVoltar: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val amarelo = MaterialTheme.colorScheme.primary

    var permissaoGranted by rememberSaveable {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA)
                    == PackageManager.PERMISSION_GRANTED
        )
    }
    val permissaoLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> permissaoGranted = granted }

    LaunchedEffect(Unit) {
        if (!permissaoGranted) permissaoLauncher.launch(Manifest.permission.CAMERA)
    }

    val haptic = LocalHapticFeedback.current
    var camera by remember { mutableStateOf<Camera?>(null) }
    var lanternaLigada by rememberSaveable { mutableStateOf(false) }
    var digitando by rememberSaveable { mutableStateOf(false) }

    // bipe + vibração confirmam a leitura antes de trocar de tela
    val aoDetectar: (String) -> Unit = { codigo ->
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        runCatching {
            ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80).startTone(ToneGenerator.TONE_PROP_BEEP, 150)
        }
        onBarcodeDetected(codigo)
    }

    if (digitando) {
        DialogoDigitarCodigo(
            onConfirmar = { codigo ->
                digitando = false
                onBarcodeDetected(codigo)
            },
            onCancelar = { digitando = false },
        )
    }

    val onBarcodeDetectedRef = rememberUpdatedState(aoDetectar)
    val jaDetectado = remember { mutableStateOf(false) }
    val previewView = remember { PreviewView(context) }
    val executor = remember { Executors.newSingleThreadExecutor() }

    DisposableEffect(permissaoGranted, lifecycleOwner) {
        if (!permissaoGranted) return@DisposableEffect onDispose { executor.shutdown() }

        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener({
            val provider = providerFuture.get()
            val preview = Preview.Builder().build().also {
                it.surfaceProvider = previewView.surfaceProvider
            }
            val scanner = BarcodeScanning.getClient()
            val imageAnalysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build().also { analysis ->
                    analysis.setAnalyzer(executor, BarcodeAnalyzer(scanner) { codigo ->
                        if (!jaDetectado.value) {
                            jaDetectado.value = true
                            onBarcodeDetectedRef.value(codigo)
                        }
                    })
                }
            try {
                provider.unbindAll()
                camera = provider.bindToLifecycle(
                    lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, imageAnalysis
                )
            } catch (_: Exception) {}
        }, ContextCompat.getMainExecutor(context))

        onDispose {
            if (providerFuture.isDone) {
                try { providerFuture.get().unbindAll() } catch (_: Exception) {}
            }
            executor.shutdown()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        if (permissaoGranted) {
            AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())

            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen),
            ) {
                val reticuloSize = 240.dp.toPx()
                val left = (size.width - reticuloSize) / 2f
                val top = (size.height - reticuloSize) / 2f
                val raio = CornerRadius(12.dp.toPx())

                drawRect(color = Color.Black.copy(alpha = 0.6f))
                drawRoundRect(
                    color = Color.Transparent,
                    topLeft = Offset(left, top),
                    size = Size(reticuloSize, reticuloSize),
                    cornerRadius = raio,
                    blendMode = BlendMode.Clear,
                )
                drawRoundRect(
                    color = amarelo,
                    topLeft = Offset(left, top),
                    size = Size(reticuloSize, reticuloSize),
                    cornerRadius = raio,
                    style = Stroke(width = 2.dp.toPx()),
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(start = 32.dp, end = 32.dp, bottom = 40.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Text(
                    text = "Aponte a câmera para o código de barras ou QR Code",
                    color = Color.White.copy(alpha = 0.85f),
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    BotaoScanner(
                        icone = if (lanternaLigada) Icons.Outlined.FlashlightOff else Icons.Outlined.FlashlightOn,
                        texto = if (lanternaLigada) "Desligar luz" else "Lanterna",
                        visivel = camera?.cameraInfo?.hasFlashUnit() == true,
                        onClick = {
                            lanternaLigada = !lanternaLigada
                            camera?.cameraControl?.enableTorch(lanternaLigada)
                        },
                    )
                    BotaoScanner(
                        icone = Icons.Outlined.Keyboard,
                        texto = "Digitar código",
                        onClick = { digitando = true },
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "Permissão de câmera necessária",
                    color = Color.White,
                    style = MaterialTheme.typography.titleSmall,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "Conceda acesso à câmera nas configurações ou digite o código manualmente.",
                    color = Color.White.copy(alpha = 0.7f),
                    style = MaterialTheme.typography.bodySmall,
                    textAlign = TextAlign.Center,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    BotaoScanner(
                        icone = Icons.Outlined.Settings,
                        texto = "Configurações",
                        onClick = {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", context.packageName, null),
                                )
                            )
                        },
                    )
                    BotaoScanner(
                        icone = Icons.Outlined.Keyboard,
                        texto = "Digitar código",
                        onClick = { digitando = true },
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .statusBarsPadding()
                .padding(16.dp)
                .align(Alignment.TopStart)
                .size(40.dp)
                .clip(MaterialTheme.shapes.medium)
                .background(Color.Black.copy(alpha = 0.4f))
                .clickable(role = Role.Button, onClick = onVoltar),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Outlined.Close,
                contentDescription = "Fechar scanner",
                tint = Color.White,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun BotaoScanner(icone: ImageVector, texto: String, onClick: () -> Unit, visivel: Boolean = true) {
    if (!visivel) return
    Row(
        modifier = Modifier
            .clip(MaterialTheme.shapes.large)
            .background(Color.Black.copy(alpha = 0.55f))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icone, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
        Text(texto, color = Color.White, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun DialogoDigitarCodigo(onConfirmar: (String) -> Unit, onCancelar: () -> Unit) {
    var codigo by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onCancelar,
        title = { Text("Digitar código") },
        text = {
            OutlinedTextField(
                value = codigo,
                onValueChange = { codigo = it.trim() },
                label = { Text("Código de barras ou interno") },
                singleLine = true,
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirmar(codigo) }, enabled = codigo.isNotBlank()) { Text("Buscar") }
        },
        dismissButton = { TextButton(onClick = onCancelar) { Text("Cancelar") } },
    )
}

private class BarcodeAnalyzer(
    private val scanner: BarcodeScanner,
    private val onDetected: (String) -> Unit,
) : ImageAnalysis.Analyzer {
    override fun analyze(imageProxy: ImageProxy) {
        val mediaImage = imageProxy.image ?: run { imageProxy.close(); return }
        val image = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
        scanner.process(image)
            .addOnSuccessListener { barcodes ->
                barcodes.firstOrNull()?.rawValue?.let(onDetected)
            }
            .addOnCompleteListener { imageProxy.close() }
    }
}
