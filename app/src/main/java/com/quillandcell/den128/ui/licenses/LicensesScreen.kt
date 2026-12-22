package com.quillandcell.den128.ui.licenses

import com.quillandcell.den128.ui.common.focusOutline
import androidx.compose.material3.Icon
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** GPL compliance: full license texts + where to get the corresponding source. */
private data class Notice(val name: String, val license: String, val asset: String, val url: String)

private val NOTICES = listOf(
    Notice("128-Bit Den and Flycast (libretro core)", "GPL-2.0-or-later", "licenses/GPL-2.0.txt",
        "https://github.com/flyinghead/flycast"),
    Notice("Libraries built into the core", "BSD, MIT, zlib, LGPL and similar", "licenses/core_libraries.txt",
        "https://github.com/flyinghead/flycast"),
    Notice("GNU GPL version 3 (may be chosen instead of version 2)", "GPL-3.0", "licenses/GPL-3.0.txt",
        "https://www.gnu.org/licenses/gpl-3.0.html"),
    Notice("Cover name list (libretro-database)", "CC BY-SA 4.0", "licenses/cover_names_CC-BY-SA-4.0.txt",
        "https://github.com/libretro/libretro-database"),
    Notice("libretro API header", "MIT", "licenses/libretro_api_MIT.txt",
        "https://github.com/libretro/libretro-common"),
    Notice("Apache Commons Compress (.zip and .7z support)", "Apache-2.0", "licenses/commons_compress_Apache-2.0.txt",
        "https://commons.apache.org/proper/commons-compress/"),
    Notice("Apache Commons IO & Lang (used by Commons Compress)", "Apache-2.0", "licenses/commons_io_lang_Apache-2.0.txt",
        "https://commons.apache.org/"),
    Notice("XZ for Java (LZMA decoding)", "0BSD", "licenses/xz_java_0BSD.txt",
        "https://tukaani.org/xz/java.html"),
)

/** Where THIS app's complete corresponding source is published (create before release). */
const val APP_SOURCE_URL = "https://github.com/quillandcell-commits/den128"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LicensesScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val uri = LocalUriHandler.current
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text("Open-source licenses") },
            navigationIcon = { IconButton(modifier = Modifier.focusOutline(), onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") } },
        )
    }) { inner ->
        LazyColumn(
            Modifier.fillMaxSize().padding(inner),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item {
                Column(Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(16.dp)) {
                    Text(
                        "128-Bit Den includes the Flycast emulator core and other free software. " +
                            "128-Bit Den itself is free software too: you may get, study, modify and share its " +
                            "complete source code under the GNU GPL.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    TextButton(modifier = Modifier.focusOutline(), onClick = { uri.openUri(APP_SOURCE_URL) }) { Text("Source code: $APP_SOURCE_URL") }
                    Text(
                        "No BIOS, games, or box art are included. You must use your own legally obtained files.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            items(NOTICES, key = { it.asset }) { n ->
                val text = remember(n.asset) { ctx.assets.open(n.asset).bufferedReader().use { it.readText() } }
                Card(
                    Modifier.widthIn(max = 720.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
                        .clickable { expanded = if (expanded == n.asset) null else n.asset },
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(n.name, style = MaterialTheme.typography.titleSmall)
                        Text(n.license, style = MaterialTheme.typography.labelMedium)
                        TextButton(modifier = Modifier.focusOutline(), onClick = { uri.openUri(n.url) }) { Text(n.url) }
                        if (expanded == n.asset) {
                            Text(text, fontFamily = FontFamily.Monospace, fontSize = 11.sp, lineHeight = 14.sp)
                        } else {
                            Text("Tap to read the full license", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}
