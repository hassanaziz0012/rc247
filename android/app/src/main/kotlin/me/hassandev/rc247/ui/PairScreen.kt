@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)

package me.hassandev.rc247.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import me.hassandev.rc247.MainViewModel
import me.hassandev.rc247.R

@Composable
fun PairScreen(model: MainViewModel, canGoBack: Boolean, snackbar: @Composable () -> Unit) {
    var code by remember { mutableStateOf("") }
    val scanner = rememberLauncherForActivityResult(ScanContract()) { result ->
        result.contents?.let(model::pair)
    }
    val scroll = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("Add a computer") },
                subtitle = { Text("Then start Claude on it from here") },
                navigationIcon = {
                    if (canGoBack) {
                        BarButton(R.drawable.ic_back, "Back", Modifier.padding(horizontal = 8.dp)) { model.showPairing(false) }
                    }
                },
                scrollBehavior = scroll,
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
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
                Step(0, "Connect Tailscale on this phone", "Use the same account as your computer.")
                Step(1, "Run this on the computer", "In the rc247 folder:", command = "bin/rc247 app setup")
                Step(2, "Scan the code it shows", "This phone is then paired with it.")
            }
            BigButton(
                "Scan code",
                {
                    scanner.launch(
                        ScanOptions()
                            .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                            .setPrompt("")
                            .setBeepEnabled(false)
                            .setOrientationLocked(false),
                    )
                },
                Modifier.fillMaxWidth(),
                icon = R.drawable.ic_scan,
            )
            // The button is inside the field, so the keyboard never covers it.
            OutlinedTextField(
                value = code,
                onValueChange = { code = it },
                label = { Text("Or paste the code") },
                singleLine = true,
                shape = MaterialTheme.shapes.large,
                trailingIcon = if (code.isBlank()) null else {
                    {
                        Button({ model.pair(code) }, shapes = ButtonDefaults.shapes(), modifier = Modifier.padding(horizontal = 8.dp)) {
                            Text("Pair")
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun Step(index: Int, title: String, detail: String, command: String? = null) {
    val colors = MaterialTheme.colorScheme
    val shape = listOf(MaterialShapes.Cookie4Sided, MaterialShapes.Sunny, MaterialShapes.Clover4Leaf)[index]
    SegmentedListItem(
        shapes = ListItemDefaults.segmentedShapes(index, 3),
        colors = ListItemDefaults.segmentedColors(containerColor = colors.surfaceContainer),
        leadingContent = {
            Box(Modifier.size(52.dp).background(colors.primary, shape.toShape()), contentAlignment = Alignment.Center) {
                Text("${index + 1}", style = MaterialTheme.typography.titleLargeEmphasized, color = colors.onPrimary)
            }
        },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(detail)
                if (command != null) {
                    Text(
                        command,
                        Modifier
                            .background(colors.inverseSurface, MaterialTheme.shapes.small)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        color = colors.inverseOnSurface,
                        fontFamily = FontFamily.Monospace,
                    )
                }
            }
        },
    ) { Text(title, style = MaterialTheme.typography.titleMediumEmphasized) }
}
