// SocialEntry.kt: the "Tu red social" card on the profile page, sends you to the welcome or to your profile

package com.mochyy.mochymusic.ui.screens.social

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.navigation.NavController
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.social.SocialIdentity
import com.mochyy.mochymusic.ui.theme.AppThemeState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SocialEntryViewModel @Inject constructor(private val identity: SocialIdentity) : ViewModel() {
    /** Where the card leads: my profile when there is a key, the welcome otherwise. */
    suspend fun destination(): String {
        identity.awaitLoaded()
        return if (identity.keys.value != null) SocialRoutes.Me else SocialRoutes.Welcome
    }
}

@Composable
fun SocialEntryCard(navController: NavController, viewModel: SocialEntryViewModel = hiltViewModel()) {
    if (!com.mochyy.mochymusic.social.SocialFeatures.Enabled) return
    val scope = rememberCoroutineScope()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(AppThemeState.palette.card)
            .clickable(role = Role.Button) { scope.launch { navController.navigate(viewModel.destination()) } }
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Icon(painterResource(R.drawable.group), contentDescription = null, tint = AppThemeState.palette.primary, modifier = Modifier.size(28.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.social_entry_title), style = socialTextStyle(15, FontWeight.Bold, AppThemeState.palette.primary))
            Text(stringResource(R.string.social_entry_subtitle), style = socialTextStyle(13, color = AppThemeState.palette.primary.copy(alpha = 0.7f)))
        }
    }
}
