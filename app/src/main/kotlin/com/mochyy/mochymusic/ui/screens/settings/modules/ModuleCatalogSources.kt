// "catalog sources" in the module store: the factory catalog (can be turned off, never removed) and the addresses of other catalogs

package com.mochyy.mochymusic.ui.screens.settings.modules

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.ui.component.PopupSheetState
import com.mochyy.mochymusic.ui.component.SheetPillButton
import com.mochyy.mochymusic.ui.component.sheetHandleRoom
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import com.mochyy.mochymusic.viewmodels.ModuleBrowserViewModel

internal fun PopupSheetState.showCatalogSources(viewModel: ModuleBrowserViewModel) {
    showWithHandle { CatalogSourcesContent(viewModel) }
}

@Composable
private fun CatalogSourcesContent(viewModel: ModuleBrowserViewModel) {
    val sources by viewModel.sources.collectAsState()
    var address by rememberSaveable { mutableStateOf("") }
    var rejected by remember { mutableStateOf(false) }
    fun add() {
        if (address.isBlank()) return
        rejected = !viewModel.addSource(address)
        if (!rejected) address = ""
    }
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(top = sheetHandleRoom() + 8.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(stringResource(R.string.catalog_sources_title), color = Color.White, fontFamily = InterFontFamily, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.catalog_sources_body), color = Color.White.copy(alpha = 0.72f), fontFamily = InterFontFamily, fontSize = 13.sp, lineHeight = 18.sp)
        sources.forEachIndexed { index, source ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.1f)).padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    if (index == 0) {
                        Text(stringResource(R.string.catalog_factory), color = Color.White, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                    }
                    Text(source.address, color = Color.White.copy(alpha = 0.62f), fontFamily = InterFontFamily, fontSize = 11.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (index == 0) {
                    Switch(checked = source.enabled, onCheckedChange = viewModel::setFactory)
                } else {
                    Text(
                        stringResource(R.string.catalog_remove), color = Color.White, fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                        modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { viewModel.removeSource(source.address) }.padding(8.dp),
                    )
                }
            }
        }
        Box(
            contentAlignment = Alignment.CenterStart,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Color.White.copy(alpha = 0.22f)).padding(horizontal = 18.dp, vertical = 13.dp),
        ) {
            if (address.isEmpty()) {
                Text(stringResource(R.string.catalog_add_hint), color = Color.White.copy(alpha = 0.48f), fontFamily = InterFontFamily, fontSize = 14.sp)
            }
            BasicTextField(
                value = address,
                onValueChange = {
                    address = it
                    rejected = false
                },
                textStyle = TextStyle(color = Color.White, fontFamily = InterFontFamily, fontSize = 14.sp),
                cursorBrush = SolidColor(Color.White),
                singleLine = true,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { add() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (rejected) ProblemText(stringResource(R.string.catalog_add_rejected))
        Spacer(Modifier.height(2.dp))
        SheetPillButton(text = stringResource(R.string.catalog_add), onClick = ::add, enabled = address.isNotBlank())
    }
}
