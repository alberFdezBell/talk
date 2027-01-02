package com.alberfdezbell.talk

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.alberfdezbell.talk.ime.HeliBoardMigration
import helium314.keyboard.settings.SettingsActivity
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

    val backupPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val result = HeliBoardMigration.importBackupZip(context, uri)
            scope.launch {
                if (result.isSuccess) {
                    vm.dismissMigrationScreen(markHandled = true)
                    snackbarHostState.showSnackbar("Configuración importada (${result.getOrDefault(0)} archivos).")
                } else {
                    snackbarHostState.showSnackbar(
                        result.exceptionOrNull()?.message ?: "Error al importar la copia de seguridad."
                    )
                }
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
            // Minimal header with app title & help icon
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

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = {
                        context.startActivity(
                            Intent(context, SettingsActivity::class.java)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }) {
                        Icon(
                            imageVector = Icons.Default.Keyboard,
                            contentDescription = "Ajustes del teclado",
                            tint = Color(0xFFD4D4D8)
                        )
                    }
                    IconButton(onClick = { vm.openHelpTutorial() }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.HelpOutline,
                            contentDescription = "Ayuda para configurar dictado",
                            tint = Color(0xFFD4D4D8)
                        )
                    }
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

    if (state.showHelpTutorial) {
        HelpTutorialDialog(
            onDismiss = { vm.dismissHelpTutorial() },
            onOpenMigration = if (state.isHeliBoardInstalled) {
                {
                    vm.dismissHelpTutorial()
                    vm.openMigrationScreen()
                }
            } else null,
            onOpenSettings = {
                val intents = listOf(
                    Intent(Settings.ACTION_INPUT_METHOD_SETTINGS),
                    Intent(Settings.ACTION_SETTINGS)
                )
                for (intent in intents) {
                    val launched = runCatching {
                        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }.isSuccess
                    if (launched) break
                }
            }
        )
    }

    if (state.showMigrationScreen) {
        HeliBoardMigrationDialog(
            onImportBackup = {
                backupPickerLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
            },
            onApplyRecommended = {
                HeliBoardMigration.applyRecommendedSettings(context)
                vm.dismissMigrationScreen(markHandled = true)
                scope.launch {
                    snackbarHostState.showSnackbar("Teclado configurado (fila de números, emojis y sin autocorrección).")
                }
            },
            onOpenHeliBoard = {
                if (!HeliBoardMigration.openHeliBoardApp(context)) {
                    scope.launch {
                        snackbarHostState.showSnackbar("No se pudo abrir HeliBoard.")
                    }
                }
            },
            onDismiss = { vm.dismissMigrationScreen(markHandled = true) }
        )
    }
}

@Composable
private fun HeliBoardMigrationDialog(
    onImportBackup: () -> Unit,
    onApplyRecommended: () -> Unit,
    onOpenHeliBoard: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = "Migrar desde HeliBoard",
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Hemos detectado que ya tienes HeliBoard instalado. Como Android aísla los datos entre apps, puedes migrar tu configuración así:",
                    fontSize = 14.sp,
                    color = Color(0xFFD4D4D8)
                )
                TutorialStep(
                    number = "1",
                    text = "Si quieres conservar tus ajustes exactos: abre HeliBoard → Copia de seguridad → Exportar (.zip) e impórtalo aquí."
                )
                TutorialStep(
                    number = "2",
                    text = "O aplica directamente la configuración recomendada (fila de números, botón de emojis y sin autocorrección)."
                )
                Spacer(modifier = Modifier.height(4.dp))
                Button(
                    onClick = onImportBackup,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color(0xFF0A0A0C)
                    )
                ) {
                    Text("Importar respaldo (.zip)", fontWeight = FontWeight.SemiBold)
                }
                FilledTonalButton(
                    onClick = onApplyRecommended,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = Color(0xFF27272A),
                        contentColor = Color.White
                    )
                ) {
                    Text("Aplicar config. recomendada")
                }
                OutlinedButton(
                    onClick = onOpenHeliBoard,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Abrir HeliBoard para exportar", color = Color(0xFFD4D4D8))
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Ahora no", color = Color(0xFFA1A1AA))
            }
        }
    )
}

@Composable
private fun HelpTutorialDialog(
    onDismiss: () -> Unit,
    onOpenMigration: (() -> Unit)? = null,
    onOpenSettings: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = "Usar Talk como teclado y dictado",
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Talk incluye el teclado completo con dictado por voz offline integrado:",
                    fontSize = 14.sp,
                    color = Color(0xFFD4D4D8)
                )
                TutorialStep(
                    number = "1",
                    text = "Abre Ajustes → Ajustes adicionales (o Sistema) → Idiomas e introducción de texto."
                )
                TutorialStep(
                    number = "2",
                    text = "Entra en Administrar teclados y activa Talk."
                )
                TutorialStep(
                    number = "3",
                    text = "Vuelve atrás a Teclado actual y selecciona Talk."
                )
                TutorialStep(
                    number = "4",
                    text = "Al pulsar el micrófono arriba a la derecha del teclado, empezará a escribir en tiempo real sin ocultar las teclas."
                )
                if (onOpenMigration != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    FilledTonalButton(
                        onClick = onOpenMigration,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = Color(0xFF27272A),
                            contentColor = Color.White
                        )
                    ) {
                        Text("Migrar configuración de HeliBoard")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onOpenSettings) {
                Text("Abrir ajustes", color = Color.White, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cerrar", color = Color(0xFFA1A1AA))
            }
        }
    )
}

@Composable
private fun TutorialStep(number: String, text: String) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = Color(0xFF27272A)
        ) {
            Box(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = number,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }
        Text(
            text = text,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            color = Color(0xFFE4E4E7)
        )
    }
}
