/*
 * Dezzy Project Original (2026)
 * Dezzy (github.com/dezzy-music)
 * Licensed Under GPL-3.0 | see git history for contributors
 * Ported from OpenTune (ui/screens/settings/AppThemeSelectorCard.kt)
 */

package com.mochyy.mochymusic.ui.firma.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.constants.AppFace
import com.mochyy.mochymusic.constants.AppFaceKey
import com.mochyy.mochymusic.constants.FirmaDynamicThemeKey
import com.mochyy.mochymusic.constants.FirmaPureBlackKey
import com.mochyy.mochymusic.constants.FirmaRandomThemeKey
import com.mochyy.mochymusic.ui.component.AppSwitch
import com.mochyy.mochymusic.ui.screens.audiolab.LabColors
import com.mochyy.mochymusic.utils.rememberEnumPreference
import com.mochyy.mochymusic.utils.rememberPreference

/**
 * "Cara de la app" selector shown inside Appearance settings (Screen 7 of approved design).
 * Switches live between Dezzy (default, unchanged) and Dezzy Firma without restarting.
 * When Firma is selected, shows its own independent options underneath.
 */
@Composable
fun FirmaAppFaceSection(
    onOpenPalettePicker: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val (appFace, setAppFace) = rememberEnumPreference(AppFaceKey, defaultValue = AppFace.DEZZY)
    val (dynamicTheme, setDynamicTheme) = rememberPreference(FirmaDynamicThemeKey, defaultValue = false)
    val (randomTheme, setRandomTheme) = rememberPreference(FirmaRandomThemeKey, defaultValue = false)
    val (pureBlack, setPureBlack) = rememberPreference(FirmaPureBlackKey, defaultValue = false)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.firma_app_face_title).uppercase(),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.8.sp,
            color = LabColors.Secondary,
        )

        Row(
            modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            FacePreviewCard(
                title = stringResource(R.string.firma_app_face_dezzy),
                description = stringResource(R.string.firma_app_face_dezzy_desc),
                selected = appFace == AppFace.DEZZY,
                isFirma = false,
                onClick = { setAppFace(AppFace.DEZZY) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
            FacePreviewCard(
                title = stringResource(R.string.firma_app_face_firma),
                description = stringResource(R.string.firma_app_face_firma_desc),
                selected = appFace == AppFace.FIRMA,
                isFirma = true,
                onClick = { setAppFace(AppFace.FIRMA) },
                modifier = Modifier.weight(1f).fillMaxHeight(),
            )
        }

        if (false) AnimatedVisibility(visible = false) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(LabColors.Row),
            ) {
                FirmaSettingNavRow(
                    title = stringResource(R.string.firma_palette_title),
                    description = stringResource(R.string.firma_palette_desc),
                    onClick = onOpenPalettePicker,
                )
                FirmaSettingDivider()
                FirmaSettingToggleRow(
                    title = stringResource(R.string.firma_dynamic_theme_title),
                    description = stringResource(R.string.firma_dynamic_theme_desc),
                    checked = dynamicTheme,
                    onCheckedChange = setDynamicTheme,
                )
                FirmaSettingDivider()
                FirmaSettingToggleRow(
                    title = stringResource(R.string.firma_random_theme_title),
                    description = stringResource(R.string.firma_random_theme_desc),
                    checked = randomTheme,
                    onCheckedChange = setRandomTheme,
                )
                FirmaSettingDivider()
                FirmaSettingToggleRow(
                    title = stringResource(R.string.firma_pure_black_title),
                    description = stringResource(R.string.firma_pure_black_desc),
                    checked = pureBlack,
                    onCheckedChange = setPureBlack,
                )
            }
        }
    }
}

@Composable
private fun FacePreviewCard(
    title: String,
    description: String,
    selected: Boolean,
    isFirma: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(18.dp)
    val borderColor = if (selected) Color.White else LabColors.CardBorder.takeIf { it.alpha > 0f } ?: Color.White.copy(alpha = 0.14f)

    Column(
        modifier = modifier
            .clip(shape)
            .background(LabColors.Row)
            .border(width = if (selected) 2.dp else 1.dp, color = borderColor, shape = shape)
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (isFirma) {
            // Dezzy Firma miniature preview (light scrim top + chips + grid + light floating pill)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(118.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF1A1A1A))
                    .padding(8.dp),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        text = stringResource(R.string.firma_theme_creator_greeting_sample),
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(
                            Modifier
                                .size(width = 24.dp, height = 7.dp)
                                .clip(CircleShape)
                                .background(Color.White),
                        )
                        Box(
                            Modifier
                                .size(width = 20.dp, height = 7.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.25f)),
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(Modifier.weight(1f).height(16.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFF2D2D2D)))
                        Box(Modifier.weight(1f).height(16.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFF2D2D2D)))
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(14.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFF5F5F5)),
                )
            }
        } else {
            // Dezzy (current) miniature preview (subtle glass gradient + floating dark bar)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(118.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xFF2B2242), Color(0xFF12101A)),
                        ),
                    )
                    .padding(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.firma_app_face_dezzy),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(14.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.16f)),
                )
            }
        }

        Text(
            text = title,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = LabColors.Primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = description,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            color = LabColors.Secondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun FirmaSettingNavRow(
    title: String,
    description: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = LabColors.Primary)
            Text(text = description, fontSize = 12.sp, color = LabColors.Secondary)
        }
        Icon(
            painter = painterResource(R.drawable.navigate_next),
            contentDescription = null,
            tint = LabColors.Secondary,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun FirmaSettingToggleRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(text = title, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = LabColors.Primary)
            Text(text = description, fontSize = 12.sp, color = LabColors.Secondary)
        }
        AppSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun FirmaSettingDivider() {
    Spacer(
        modifier = Modifier
            .fillMaxWidth()
            .height(0.5.dp)
            .padding(horizontal = 14.dp)
            .background(Color.White.copy(alpha = 0.08f)),
    )
}
