package me.hassandev.rc247.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import me.hassandev.rc247.MainViewModel
import me.hassandev.rc247.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PairScreen(model: MainViewModel, canGoBack: Boolean, snackbar: @Composable () -> Unit) {
    var code by remember { mutableStateOf("") }
    val scanner = rememberLauncherForActivityResult(ScanContract()) { result ->
        result.contents?.let(model::pair)
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Add a computer") },
                navigationIcon = {
                    if (canGoBack) {
                        IconButton(onClick = { model.showPairing(false) }) {
                            Icon(painterResource(R.drawable.ic_back), contentDescription = "Back")
                        }
                    }
                },
            )
        },
        snackbarHost = snackbar,
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("1. Connect Tailscale on this phone, with the same account as your computer.")
            Text("2. On the computer, in the rc247 folder, run:")
            Text(
                "bin/rc247 app setup",
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.primary,
            )
            Text("3. Scan the code it shows.")
            Button(
                onClick = {
                    scanner.launch(
                        ScanOptions()
                            .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                            .setPrompt("")
                            .setBeepEnabled(false)
                            .setOrientationLocked(false),
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Scan code") }
            OutlinedTextField(
                value = code,
                onValueChange = { code = it },
                label = { Text("Or paste the code") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            if (code.isNotBlank()) {
                TextButton(onClick = { model.pair(code) }) { Text("Pair") }
            }
        }
    }
}
