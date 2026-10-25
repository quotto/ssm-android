package com.simplesubscriptionmanager

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.json.JSONObject

internal data class LicenseNotice(val name: String, val content: String, val url: String)

internal data class OpenSourceLibrary(
    val id: String,
    val name: String,
    val licenses: List<LicenseNotice>,
)

internal fun parseOpenSourceLibraries(json: String): List<OpenSourceLibrary> {
    val root = JSONObject(json)
    val notices = root.getJSONObject("licenses")
    val libraries = root.getJSONArray("libraries")
    return (0 until libraries.length()).map { index ->
        val library = libraries.getJSONObject(index)
        val licenseIds = library.getJSONArray("licenses")
        OpenSourceLibrary(
            id = library.getString("uniqueId"),
            name = library.optString("name").ifBlank { library.getString("uniqueId") },
            licenses = (0 until licenseIds.length()).map { licenseIndex ->
                val id = licenseIds.getString(licenseIndex)
                val notice = notices.getJSONObject(id)
                LicenseNotice(
                    name = notice.optString("name").ifBlank { id },
                    content = notice.optString("content"),
                    url = notice.optString("url"),
                )
            },
        )
    }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
}

@Composable
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
internal fun OpenSourceLicensesScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val result = remember {
        runCatching {
            context.resources.openRawResource(R.raw.aboutlibraries).bufferedReader().use { reader ->
                parseOpenSourceLibraries(reader.readText())
            }
        }
    }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val selected = result.getOrNull()?.firstOrNull { it.id == selectedId }
    val leave = {
        if (selected != null) selectedId = null else onBack()
    }
    BackHandler(enabled = selected != null) { selectedId = null }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = leave, modifier = Modifier.testTag("licenses_back")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                },
                title = {
                    Text(
                        text = selected?.name ?: stringResource(R.string.open_source_licenses),
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.testTag("licenses_heading"),
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        when {
            result.isFailure -> Text(
                text = stringResource(R.string.open_source_licenses_load_error),
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(padding).padding(16.dp).testTag("licenses_error"),
            )
            selected != null -> LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding).testTag("licenses_detail"),
            ) {
                selected.licenses.forEach { notice ->
                    item {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(notice.name, style = MaterialTheme.typography.titleMedium)
                            if (notice.content.isNotBlank()) {
                                Text(notice.content, style = MaterialTheme.typography.bodyMedium)
                            } else {
                                Text(notice.url, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding).testTag("licenses_list"),
            ) {
                items(result.getOrThrow(), key = { it.id }) { library ->
                    Column(
                        modifier = Modifier.fillMaxWidth()
                            .clickable { selectedId = library.id }
                            .testTag("license_item_${library.id}")
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(library.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            library.licenses.joinToString { it.name },
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}
