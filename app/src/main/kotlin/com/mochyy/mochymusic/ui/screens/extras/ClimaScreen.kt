// ClimaScreen.kt: music for the weather. Off until the person turns it on; the weather comes from Open-Meteo (no key) using an
// approximate location or a typed city. Shows the weather and opens a search for music that fits it.

package com.mochyy.mochymusic.ui.screens.extras

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.extras.clima.ClimaDato
import com.mochyy.mochymusic.extras.clima.ClimaNow
import com.mochyy.mochymusic.extras.clima.Condicion
import com.mochyy.mochymusic.extras.clima.label
import com.mochyy.mochymusic.ui.screens.search.searchRoute

@Composable
fun ClimaScreen(navController: NavController) {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(ClimaNow.isEnabled(context)) }
    var city by remember { mutableStateOf(ClimaNow.city(context)) }
    var reload by remember { mutableIntStateOf(0) }
    val weather by produceState<ClimaDato?>(null, enabled, reload) { value = ClimaNow.current(context) }
    val locationAsk = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { reload++ }

    ExPage(stringResource(R.string.extras_clima_title), navController) {
        ExText(stringResource(R.string.extras_clima_intro), secondary = true)
        ExCard {
            ExSwitchRow(stringResource(R.string.extras_clima_on), stringResource(R.string.extras_clima_privacy), enabled) {
                enabled = it
                ClimaNow.setEnabled(context, it)
            }
        }
        if (enabled) {
            ExCard {
                ExText(stringResource(R.string.extras_clima_place), size = 16, bold = true)
                OutlinedTextField(
                    value = city, onValueChange = { city = it.take(60) },
                    label = { ExText(stringResource(R.string.extras_clima_city_hint), size = 12, secondary = true) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { ClimaNow.setCity(context, city); reload++ }),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExButton(stringResource(R.string.extras_clima_use_city), selected = city.isNotBlank(), enabled = city.isNotBlank()) {
                        ClimaNow.setCity(context, city); reload++
                    }
                    ExButton(stringResource(R.string.extras_clima_use_location), selected = false) {
                        city = ""
                        ClimaNow.setCity(context, "")
                        if (ClimaNow.hasLocationPermission(context)) reload++ else locationAsk.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                    }
                }
                ExText(stringResource(R.string.extras_clima_location_note), size = 12, secondary = true)
            }
            val w = weather
            ExCard {
                if (w == null) {
                    ExText(stringResource(R.string.extras_clima_none), secondary = true)
                } else {
                    ExText(stringResource(R.string.extras_clima_now), size = 13, secondary = true)
                    ExText(w.condicion.label(context), size = 34, bold = true)
                    ExText(listOfNotNull("${w.tempC}°C", w.lugar).joinToString(" - "), size = 16, secondary = true)
                    val query = stringResource(
                        when {
                            w.condicion == Condicion.LLUVIA || w.condicion == Condicion.TORMENTA -> R.string.extras_clima_q_rain
                            w.condicion == Condicion.VIENTO -> R.string.extras_clima_q_wind
                            w.tempC <= 10 || w.condicion == Condicion.NIEVE -> R.string.extras_clima_q_cold
                            w.condicion == Condicion.SOL -> R.string.extras_clima_q_sun
                            else -> R.string.extras_clima_q_calm
                        },
                    )
                    ExButton(stringResource(R.string.extras_clima_find)) { navController.navigate(searchRoute(query)) }
                }
            }
        }
    }
}
