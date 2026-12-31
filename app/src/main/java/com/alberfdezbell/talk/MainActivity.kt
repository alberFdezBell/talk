package com.alberfdezbell.talk

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch

private val TalkColorScheme = darkColorScheme(
    primary = Color(0xFFFFFFFF),
    onPrimary = Color(0xFF0A0A0C),
    secondary = Color(0xFF27272A),
    onSecondary = Color(0xFFFAFAFA),
    background = Color(0xFF0A0A0C),
    onBackground = Color(0xFFFAFAFA),
    surface = Color(0xFF141418),
    onSurface = Color(0xFFFAFAFA),
    error = Color(0xFFEF4444),
    onError = Color(0xFFFFFFFF)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = TalkColorScheme) {
                TalkScreen()
            }
        }
    }
}

@Composable
fun TalkScreen(vm: TalkViewModel = viewModel()) {
    val state by vm.uiState.collectAsState()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val focusManager = LocalFocusManager.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                vm.pauseListening()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    var textFieldValue by remember {
        mutableStateOf(TextFieldValue(state.displayText))
    }

    LaunchedEffect(state.displayText, state.isListening) {
        if (state.isListening || state.displayText != textFieldValue.text) {
            textFieldValue = TextFieldValue(
                text = state.displayText,
                selection = TextRange(state.displayText.length)
            )
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            focusManager.clearFocus()
            vm.toggleListening()
        } else {
            scope.launch {
                snackbarHostState.showSnackbar("Permiso de micrófono necesario para transcribir.")
            }
        }
    }

    LaunchedEffect(state.errorMessage) {
        val msg = state.errorMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            vm.clearError()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(innerPadding)
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Minimal header with app title & quick ES/EN selector
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Talk",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    if (state.isModelLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    LanguageChip(
                        label = "ES",
                        selected = state.language == "es",
                        onClick = { vm.setLanguage("es") }
                    )
                    LanguageChip(
                        label = "EN",
                        selected = state.language == "en",
                        onClick = { vm.setLanguage("en") }
                    )
                }
            }

            // Editable transcription text field
            OutlinedTextField(
                value = textFieldValue,
                onValueChange = { newValue ->
                    textFieldValue = newValue
                    if (newValue.text != state.displayText) {
                        vm.onTextEdited(newValue.text)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .onFocusChanged { focusState ->
                        if (focusState.isFocused) {
                            vm.onTextFieldFocused()
                        }
                    },
                placeholder = {
                    Text(
                        text = if (state.isModelLoading) {
                            "Preparando modelo offline…"
                        } else {
                            "Escribe aquí o pulsa el micrófono para hablar…"
                        },
                        color = Color(0xFF71717A)
                    )
                },
                textStyle = TextStyle(
                    fontSize = 18.sp,
                    lineHeight = 26.sp,
                    color = MaterialTheme.colorScheme.onSurface
                ),
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    focusedBorderColor = Color(0xFF3F3F46),
                    unfocusedBorderColor = Color(0xFF27272A),
                    cursorColor = Color.White
                )
            )

            // 1. Delete button (above Copy) with confirmation
            FilledTonalButton(
                onClick = { vm.requestClearConfirmation() },
                enabled = state.displayText.isNotEmpty(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = Color(0xFF1F1618),
                    contentColor = Color(0xFFFCA5A5),
                    disabledContainerColor = Color(0xFF141418),
                    disabledContentColor = Color(0xFF52525B)
                )
            ) {
                Icon(
                    imageVector = Icons.Default.DeleteOutline,
                    contentDescription = "Eliminar texto"
                )
                Spacer(modifier = Modifier.size(8.dp))
                Text("Eliminar", fontSize = 15.sp, fontWeight = FontWeight.Medium)
            }

            // 2. Copy button (above Microphone)
            FilledTonalButton(
                onClick = {
                    val textToCopy = state.displayText
                    if (state.isListening) {
                        vm.pauseListening()
                    }
                    if (textToCopy.isNotEmpty()) {
                        clipboard.setText(AnnotatedString(textToCopy))
                        scope.launch {
                            snackbarHostState.showSnackbar("Texto copiado al portapapeles")
                        }
                    }
                },
                enabled = state.displayText.isNotEmpty(),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = Color(0xFF27272A),
                    contentColor = Color.White,
                    disabledContainerColor = Color(0xFF141418),
                    disabledContentColor = Color(0xFF52525B)
                )
            ) {
                Icon(
                    imageVector = Icons.Default.ContentCopy,
                    contentDescription = "Copiar texto"
                )
                Spacer(modifier = Modifier.size(8.dp))
                Text("Copiar", fontSize = 15.sp, fontWeight = FontWeight.Medium)
            }

            // 3. Microphone button (bottom, full width)
            val micBg by animateColorAsState(
                targetValue = if (state.isListening) Color(0xFFDC2626) else Color(0xFFFFFFFF),
                label = "micBg"
            )
            val micFg by animateColorAsState(
                targetValue = if (state.isListening) Color(0xFFFFFFFF) else Color(0xFF0A0A0C),
                label = "micFg"
            )

            Button(
                onClick = {
                    if (state.isModelLoading) {
                        scope.launch {
                            snackbarHostState.showSnackbar("Preparando modelo offline, espera un segundo…")
                        }
                        return@Button
                    }
                    if (!state.isModelReady) {
                        scope.launch {
                            snackbarHostState.showSnackbar(state.modelError ?: "Error cargando modelo. Reintentando…")
                        }
                        vm.retryLoadModels()
                        return@Button
                    }
                    val hasPerm = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.RECORD_AUDIO
                    ) == PackageManager.PERMISSION_GRANTED

                    if (!hasPerm) {
                        permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    } else {
                        focusManager.clearFocus()
                        vm.toggleListening()
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = micBg,
                    contentColor = micFg
                )
            ) {
                Icon(
                    imageVector = if (state.isListening) Icons.Default.Stop else Icons.Default.Mic,
                    contentDescription = if (state.isListening) "Pausar escucha" else "Hablar",
                    modifier = Modifier.size(28.dp)
                )
            }
        }
    }

    if (state.showClearConfirm) {
        AlertDialog(
            onDismissRequest = { vm.dismissClearConfirmation() },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("¿Eliminar texto?") },
            text = { Text("Se borrará todo el texto actual del cuadro.") },
            confirmButton = {
                TextButton(onClick = { vm.confirmClearText() }) {
                    Text("Eliminar", color = Color(0xFFEF4444))
                }
            },
            dismissButton = {
                TextButton(onClick = { vm.dismissClearConfirmation() }) {
                    Text("Cancelar", color = Color.White)
                }
            }
        )
    }
}

@Composable
private fun LanguageChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = if (selected) Color.White else Color(0xFF1F1F23)
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) Color(0xFF0A0A0C) else Color(0xFFA1A1AA)
            )
        }
    }
}
