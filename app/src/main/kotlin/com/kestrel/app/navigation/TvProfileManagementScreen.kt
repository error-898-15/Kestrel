// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.app.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.kestrel.core.designsystem.TvModalFocusScope
import com.kestrel.core.designsystem.rememberKestrelImageRequest
import com.kestrel.core.designsystem.tvBlockFocus
import com.kestrel.core.designsystem.tvFocusable
import com.kestrel.core.network.AvatarSearchClient
import com.kestrel.core.network.OnlineAvatarResult
import com.kestrel.domain.model.UserProfile
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

private enum class TvProfileRightMode {
    PREFERENCES,
    AVATAR_PICKER
}

private data class TvAvatarCategory(
    val title: String,
    val avatars: List<OnlineAvatarResult>
)

private val TvProfileBgColors = listOf(
    0xFF0D9488L to "Ocean Teal",
    0xFF1976D2L to "Cobalt Blue",
    0xFF7C3AEDL to "Royal Violet",
    0xFFDC2626L to "Crimson Red",
    0xFFD97706L to "Warm Amber",
    0xFF059669L to "Emerald",
    0xFF2563EBL to "Electric Blue",
    0xFF334155L to "Midnight Slate"
)

private val TvAvatarCategories = listOf(
    TvAvatarCategory(
        title = "Frieren & Fantasy",
        avatars = listOf(
            OnlineAvatarResult("frieren", "Frieren", "https://cdn.myanimelist.net/images/characters/7/525105.jpg"),
            OnlineAvatarResult("fern", "Fern", "https://cdn.myanimelist.net/images/characters/13/525107.jpg"),
            OnlineAvatarResult("stark", "Stark", "https://cdn.myanimelist.net/images/characters/16/525106.jpg"),
            OnlineAvatarResult("himmel", "Himmel", "https://cdn.myanimelist.net/images/characters/10/526057.jpg"),
            OnlineAvatarResult("emilia", "Emilia", "https://cdn.myanimelist.net/images/characters/16/305166.jpg")
        )
    ),
    TvAvatarCategory(
        title = "Jujutsu Kaisen",
        avatars = listOf(
            OnlineAvatarResult("gojo", "Satoru Gojo", "https://cdn.myanimelist.net/images/characters/15/422168.jpg"),
            OnlineAvatarResult("yuji", "Yuji Itadori", "https://cdn.myanimelist.net/images/characters/6/467646.jpg"),
            OnlineAvatarResult("megumi", "Megumi Fushiguro", "https://cdn.myanimelist.net/images/characters/2/392689.jpg"),
            OnlineAvatarResult("nobara", "Nobara Kugisaki", "https://cdn.myanimelist.net/images/characters/12/422313.jpg"),
            OnlineAvatarResult("sukuna", "Ryomen Sukuna", "https://cdn.myanimelist.net/images/characters/6/431156.jpg")
        )
    ),
    TvAvatarCategory(
        title = "Action & Classics",
        avatars = listOf(
            OnlineAvatarResult("levi", "Levi Ackerman", "https://cdn.myanimelist.net/images/characters/2/241413.jpg"),
            OnlineAvatarResult("mikasa", "Mikasa Ackerman", "https://cdn.myanimelist.net/images/characters/9/215563.jpg"),
            OnlineAvatarResult("eren", "Eren Yeager", "https://cdn.myanimelist.net/images/characters/10/216895.jpg"),
            OnlineAvatarResult("luffy", "Monkey D. Luffy", "https://cdn.myanimelist.net/images/characters/9/310307.jpg"),
            OnlineAvatarResult("zoro", "Roronoa Zoro", "https://cdn.myanimelist.net/images/characters/3/100534.jpg"),
            OnlineAvatarResult("naruto", "Naruto Uzumaki", "https://cdn.myanimelist.net/images/characters/2/284121.jpg")
        )
    ),
    TvAvatarCategory(
        title = "Mind Games & Drama",
        avatars = listOf(
            OnlineAvatarResult("l_lawliet", "L Lawliet", "https://cdn.myanimelist.net/images/characters/10/249647.jpg"),
            OnlineAvatarResult("lelouch", "Lelouch Lamperouge", "https://cdn.myanimelist.net/images/characters/8/406163.jpg"),
            OnlineAvatarResult("kaneki", "Ken Kaneki", "https://cdn.myanimelist.net/images/characters/15/307255.jpg"),
            OnlineAvatarResult("killua", "Killua Zoldyck", "https://cdn.myanimelist.net/images/characters/2/327920.jpg"),
            OnlineAvatarResult("mikey", "Manjirou Sano", "https://cdn.myanimelist.net/images/characters/14/440129.jpg")
        )
    )
)

private val TvAvatarQuickChips = listOf("Gojo", "Frieren", "Luffy", "Zoro", "Naruto", "Levi", "Kaneki", "Eren")
private val TvHighlightOrange = Color(0xFFF97316)

@Composable
fun TvProfileManagementScreen(
    profiles: List<UserProfile>,
    activeProfileId: String,
    startInCreateMode: Boolean = false,
    okHttpClient: OkHttpClient,
    onSelectProfile: (String) -> Unit,
    onAddProfile: (name: String, avatarColorHex: Long, avatarUrl: String?) -> Unit,
    onUpdateProfile: (id: String, name: String, avatarColorHex: Long, avatarUrl: String?) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val initialProfile = remember(profiles, activeProfileId) {
        profiles.firstOrNull { it.id == activeProfileId } ?: profiles.first()
    }

    var isCreatingNew by remember(startInCreateMode) { mutableStateOf(startInCreateMode) }
    var editingProfileId by remember(initialProfile.id, startInCreateMode) {
        mutableStateOf(if (startInCreateMode) "" else initialProfile.id)
    }
    var draftName by remember(editingProfileId, isCreatingNew) {
        mutableStateOf(
            if (isCreatingNew) "Profile ${profiles.size + 1}"
            else profiles.firstOrNull { it.id == editingProfileId }?.name ?: initialProfile.name
        )
    }
    var draftColorHex by remember(editingProfileId, isCreatingNew) {
        mutableLongStateOf(
            if (isCreatingNew) TvProfileBgColors.first().first
            else profiles.firstOrNull { it.id == editingProfileId }?.avatarColorHex ?: initialProfile.avatarColorHex
        )
    }
    var draftAvatarUrl by remember(editingProfileId, isCreatingNew) {
        mutableStateOf(
            if (isCreatingNew) null
            else profiles.firstOrNull { it.id == editingProfileId }?.avatarUrl
        )
    }

    var rightMode by remember { mutableStateOf(TvProfileRightMode.PREFERENCES) }
    var showNameDialog by remember { mutableStateOf(false) }
    var showBgPicker by remember { mutableStateOf(false) }
    var isSavingAvatar by remember { mutableStateOf(false) }

    // Online search state for avatar picker
    var avatarSearchQuery by remember { mutableStateOf("") }
    var isSearchingAvatars by remember { mutableStateOf(false) }
    var onlineAvatars by remember { mutableStateOf<List<OnlineAvatarResult>>(emptyList()) }
    var searchError by remember { mutableStateOf<String?>(null) }

    fun triggerAvatarSearch(query: String) {
        val clean = query.trim()
        if (clean.isEmpty()) return
        scope.launch {
            isSearchingAvatars = true
            searchError = null
            val results = AvatarSearchClient.searchAvatars(okHttpClient, clean)
            onlineAvatars = results
            if (results.isEmpty()) {
                searchError = "No avatars found for \"$clean\". Try another character name or paste a direct image URL."
            }
            isSearchingAvatars = false
        }
    }

    fun selectAndDownloadAvatar(url: String) {
        draftAvatarUrl = url
        scope.launch {
            isSavingAvatar = true
            val localFileUri = AvatarSearchClient.downloadAvatarToInternalStorage(
                context = context,
                okHttpClient = okHttpClient,
                imageUrl = url
            )
            if (!localFileUri.isNullOrBlank()) {
                draftAvatarUrl = localFileUri
            }
            isSavingAvatar = false
        }
    }

    fun commitAndExit() {
        val cleanName = draftName.trim().ifBlank { "Profile" }
        scope.launch {
            isSavingAvatar = true
            val currentAvatar = draftAvatarUrl
            val finalAvatarUrl = if (!currentAvatar.isNullOrBlank() &&
                (currentAvatar.startsWith("http://", ignoreCase = true) ||
                    currentAvatar.startsWith("https://", ignoreCase = true))
            ) {
                AvatarSearchClient.downloadAvatarToInternalStorage(
                    context = context,
                    okHttpClient = okHttpClient,
                    imageUrl = currentAvatar
                ) ?: currentAvatar
            } else {
                currentAvatar
            }
            isSavingAvatar = false
            if (isCreatingNew) {
                onAddProfile(cleanName, draftColorHex, finalAvatarUrl)
            } else if (editingProfileId.isNotBlank()) {
                onUpdateProfile(editingProfileId, cleanName, draftColorHex, finalAvatarUrl)
                onSelectProfile(editingProfileId)
            }
            onDismiss()
        }
    }

    BackHandler {
        when {
            showNameDialog -> showNameDialog = false
            rightMode == TvProfileRightMode.AVATAR_PICKER -> rightMode = TvProfileRightMode.PREFERENCES
            else -> onDismiss()
        }
    }

    val panelBaseColor = Color(draftColorHex)
    val panelDarkColor = Color(
        red = (panelBaseColor.red * 0.34f).coerceIn(0f, 1f),
        green = (panelBaseColor.green * 0.34f).coerceIn(0f, 1f),
        blue = (panelBaseColor.blue * 0.34f).coerceIn(0f, 1f),
        alpha = 1f
    )
    val avatarReq = rememberKestrelImageRequest(draftAvatarUrl, emptyMap(), 360, 360)

    val profileNameFocus = remember { FocusRequester() }
    val changeBgFocus = remember { FocusRequester() }
    val deleteProfileFocus = remember { FocusRequester() }
    val cancelFocus = remember { FocusRequester() }
    val doneFocus = remember { FocusRequester() }
    val avatarBackFocus = remember { FocusRequester() }

    LaunchedEffect(rightMode) {
        if (rightMode == TvProfileRightMode.AVATAR_PICKER) {
            runCatching { avatarBackFocus.requestFocus() }
        } else {
            runCatching { profileNameFocus.requestFocus() }
        }
    }

    TvModalFocusScope(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0A0B0E)),
        initialFocus = profileNameFocus,
        onDismissRequest = {
            when {
                showNameDialog -> showNameDialog = false
                rightMode == TvProfileRightMode.AVATAR_PICKER -> rightMode = TvProfileRightMode.PREFERENCES
                else -> onDismiss()
            }
        }
    ) {
        Row(modifier = Modifier.fillMaxSize().tvBlockFocus(showNameDialog)) {
            // LEFT 40% PANEL: Textured/Gradient Backdrop + White-Ringed Circular Avatar + Name
            Box(
                modifier = Modifier
                    .weight(0.40f)
                    .fillMaxHeight()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                panelBaseColor.copy(alpha = 0.72f),
                                panelDarkColor
                            )
                        )
                    )
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                panelBaseColor.copy(alpha = 0.38f),
                                Color.Black.copy(alpha = 0.42f)
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                    modifier = Modifier.padding(24.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Box(
                            modifier = Modifier
                                .size(176.dp)
                                .clip(CircleShape)
                                .background(panelBaseColor)
                                .border(4.dp, Color.White, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            if (avatarReq != null) {
                                AsyncImage(
                                    model = avatarReq,
                                    contentDescription = draftName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Text(
                                    text = draftName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "K",
                                    fontSize = 68.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White
                                )
                            }
                        }
                        if (isSavingAvatar) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.85f))
                                    .border(2.dp, TvHighlightOrange, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = TvHighlightOrange
                                )
                            }
                        }
                    }

                    Text(
                        text = draftName.ifBlank { "Profile" },
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    if (isSavingAvatar) {
                        Text(
                            text = "Downloading avatar offline...",
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.8f)
                        )
                    }
                }
            }

            // RIGHT 60% PANEL: Profile Preferences OR Choose an avatar
            Box(
                modifier = Modifier
                    .weight(0.60f)
                    .fillMaxHeight()
                    .background(Color(0xFF0A0B0E))
                    .padding(horizontal = 44.dp, vertical = 32.dp)
            ) {
                when (rightMode) {
                    TvProfileRightMode.PREFERENCES -> {
                        val hasDeleteRow = !isCreatingNew && profiles.size > 1
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .verticalScroll(rememberScrollState())
                                    .padding(bottom = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(18.dp)
                            ) {
                                // Profile switcher strip so user can switch which profile they're editing or add new
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    items(profiles, key = { it.id }) { profile ->
                                        val selected = !isCreatingNew && profile.id == editingProfileId
                                        Box(
                                            modifier = Modifier
                                                .tvFocusable(
                                                    shape = CircleShape,
                                                    focusedScale = 1.04f,
                                                    focusedBorderColor = TvHighlightOrange,
                                                    unfocusedBorderColor = if (selected) TvHighlightOrange else Color.White.copy(alpha = 0.16f),
                                                    focusedBackground = Color(0xFF23262E),
                                                    unfocusedBackground = if (selected) TvHighlightOrange.copy(alpha = 0.18f) else Color(0xFF15171C),
                                                    onClick = {
                                                        isCreatingNew = false
                                                        editingProfileId = profile.id
                                                        draftName = profile.name
                                                        draftColorHex = profile.avatarColorHex
                                                        draftAvatarUrl = profile.avatarUrl
                                                    }
                                                )
                                                .padding(horizontal = 14.dp, vertical = 7.dp)
                                        ) {
                                            Text(
                                                text = profile.name,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (selected) TvHighlightOrange else Color.White
                                            )
                                        }
                                    }
                                    item(key = "tv_prof_new") {
                                        Row(
                                            modifier = Modifier
                                                .tvFocusable(
                                                    shape = CircleShape,
                                                    focusedScale = 1.04f,
                                                    focusedBorderColor = TvHighlightOrange,
                                                    unfocusedBorderColor = if (isCreatingNew) TvHighlightOrange else Color.White.copy(alpha = 0.16f),
                                                    focusedBackground = Color(0xFF23262E),
                                                    unfocusedBackground = if (isCreatingNew) TvHighlightOrange.copy(alpha = 0.18f) else Color(0xFF15171C),
                                                    onClick = {
                                                        isCreatingNew = true
                                                        editingProfileId = ""
                                                        draftName = "Profile ${profiles.size + 1}"
                                                        draftColorHex = TvProfileBgColors.first().first
                                                        draftAvatarUrl = null
                                                    }
                                                )
                                                .padding(horizontal = 14.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Add,
                                                contentDescription = null,
                                                tint = if (isCreatingNew) TvHighlightOrange else Color.White,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Text(
                                                text = "New Profile",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isCreatingNew) TvHighlightOrange else Color.White
                                            )
                                        }
                                    }
                                }

                                Text(
                                    text = if (isCreatingNew) "Create Profile" else "Profile Preferences",
                                    fontSize = 28.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White
                                )

                                // Menu Rows matching IMG_20261129_194909_60eb5a7f.jpg
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    TvPreferenceMenuRow(
                                        title = "Profile Name",
                                        trailingValue = draftName,
                                        focusRequester = profileNameFocus,
                                        onClick = { showNameDialog = true }
                                    )

                                    TvPreferenceMenuRow(
                                        title = "Change Avatar",
                                        trailingValue = "Online & Gallery",
                                        onClick = { rightMode = TvProfileRightMode.AVATAR_PICKER }
                                    )

                                    TvPreferenceMenuRow(
                                        title = "Change Background",
                                        trailingValue = TvProfileBgColors.firstOrNull { it.first == draftColorHex }?.second ?: "Custom",
                                        trailingColorSwatch = Color(draftColorHex),
                                        focusRequester = changeBgFocus,
                                        modifier = if (!hasDeleteRow && !showBgPicker) {
                                            Modifier.focusProperties { down = doneFocus }
                                        } else Modifier,
                                        onClick = { showBgPicker = !showBgPicker }
                                    )

                                    if (showBgPicker) {
                                        LazyRow(
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            contentPadding = PaddingValues(vertical = 8.dp)
                                        ) {
                                            items(TvProfileBgColors, key = { it.first }) { (hex, _) ->
                                                val selected = draftColorHex == hex
                                                Box(
                                                    modifier = Modifier
                                                        .size(44.dp)
                                                        .tvFocusable(
                                                            shape = CircleShape,
                                                            focusedScale = 1.12f,
                                                            focusedBorderColor = Color.White,
                                                            unfocusedBorderColor = if (selected) Color.White else Color.White.copy(alpha = 0.2f),
                                                            focusedBackground = Color(hex),
                                                            unfocusedBackground = Color(hex),
                                                            onClick = { draftColorHex = hex }
                                                        ),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    if (selected) {
                                                        Icon(
                                                            imageVector = Icons.Outlined.Check,
                                                            contentDescription = null,
                                                            tint = Color.White,
                                                            modifier = Modifier.size(20.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    if (hasDeleteRow) {
                                        TvPreferenceMenuRow(
                                            title = "Delete Profile",
                                            trailingValue = "Remove",
                                            isDestructive = true,
                                            focusRequester = deleteProfileFocus,
                                            modifier = Modifier.focusProperties { down = doneFocus },
                                            onClick = {
                                                onDeleteProfile(editingProfileId)
                                                onDismiss()
                                            }
                                        )
                                    }
                                }
                            }

                            // Bottom-right DONE & Cancel actions matching screenshot
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Avatars selected online are downloaded & saved offline.",
                                    fontSize = 12.sp,
                                    color = Color.White.copy(alpha = 0.5f),
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 16.dp)
                                )

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .focusProperties {
                                                right = doneFocus
                                                if (!showBgPicker) {
                                                    up = if (hasDeleteRow) deleteProfileFocus else changeBgFocus
                                                }
                                            }
                                            .tvFocusable(
                                                shape = RoundedCornerShape(4.dp),
                                                focusedScale = 1.04f,
                                                focusedBorderColor = Color.White,
                                                unfocusedBorderColor = Color.White.copy(alpha = 0.28f),
                                                focusedBackground = Color.White.copy(alpha = 0.14f),
                                                unfocusedBackground = Color.Transparent,
                                                focusRequester = cancelFocus,
                                                onClick = onDismiss
                                            )
                                            .padding(horizontal = 24.dp, vertical = 12.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "CANCEL",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 1.sp,
                                            color = Color.White.copy(alpha = 0.8f)
                                        )
                                    }

                                    Box(
                                        modifier = Modifier
                                            .width(172.dp)
                                            .focusProperties {
                                                left = cancelFocus
                                                if (!showBgPicker) {
                                                    up = if (hasDeleteRow) deleteProfileFocus else changeBgFocus
                                                }
                                            }
                                            .tvFocusable(
                                                shape = RoundedCornerShape(4.dp),
                                                focusedScale = 1.04f,
                                                focusedBorderColor = Color.White,
                                                unfocusedBorderColor = Color.White.copy(alpha = 0.72f),
                                                focusedBackground = TvHighlightOrange,
                                                unfocusedBackground = Color(0xFF14161B),
                                                focusRequester = doneFocus,
                                                onClick = { commitAndExit() }
                                            )
                                            .padding(vertical = 12.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = if (isSavingAvatar) "SAVING..." else "DONE",
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            letterSpacing = 1.2.sp,
                                            color = Color.White
                                        )
                                    }
                                }
                            }
                        }
                    }

                    TvProfileRightMode.AVATAR_PICKER -> {
                        val searchInputFocusRequester = remember { FocusRequester() }
                        val keyboardController = LocalSoftwareKeyboardController.current
                        var searchFocused by remember { mutableStateOf(false) }

                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            // Header Row: Back + "Choose an avatar" + Done
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .tvFocusable(
                                                shape = CircleShape,
                                                focusedScale = 1.08f,
                                                focusedBorderColor = TvHighlightOrange,
                                                focusedBackground = Color.White.copy(alpha = 0.16f),
                                                unfocusedBackground = Color.White.copy(alpha = 0.08f),
                                                focusRequester = avatarBackFocus,
                                                onClick = { rightMode = TvProfileRightMode.PREFERENCES }
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                            contentDescription = "Back",
                                            tint = Color.White,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                    Text(
                                        text = "Choose an avatar",
                                        fontSize = 26.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = Color.White
                                    )
                                }

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (draftAvatarUrl != null) {
                                        Box(
                                            modifier = Modifier
                                                .tvFocusable(
                                                    shape = CircleShape,
                                                    focusedBorderColor = Color.White,
                                                    focusedBackground = Color.White.copy(alpha = 0.16f),
                                                    unfocusedBackground = Color(0xFF1A1B1E),
                                                    onClick = { draftAvatarUrl = null }
                                                )
                                                .padding(horizontal = 14.dp, vertical = 8.dp)
                                        ) {
                                            Text(
                                                text = "Use Initial",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color.White
                                            )
                                        }
                                    }
                                    Box(
                                        modifier = Modifier
                                            .tvFocusable(
                                                shape = CircleShape,
                                                focusedScale = 1.04f,
                                                focusedBorderColor = Color.White,
                                                focusedBackground = TvHighlightOrange,
                                                unfocusedBackground = TvHighlightOrange.copy(alpha = 0.88f),
                                                onClick = { rightMode = TvProfileRightMode.PREFERENCES }
                                            )
                                            .padding(horizontal = 18.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = "Done",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.Black
                                        )
                                    }
                                }
                            }

                            // Online Search Bar (searches Jikan / AniList or direct URL & downloads locally)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(44.dp)
                                        .tvFocusable(
                                            shape = RoundedCornerShape(12.dp),
                                            focusedScale = 1.0f,
                                            focusedBorderColor = TvHighlightOrange,
                                            unfocusedBorderColor = Color.White.copy(alpha = 0.16f),
                                            focusedBackground = Color(0xFF1C1F26),
                                            unfocusedBackground = Color(0xFF14161B),
                                            onClick = {
                                                searchInputFocusRequester.requestFocus()
                                                keyboardController?.show()
                                            }
                                        )
                                        .padding(horizontal = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Search,
                                        contentDescription = null,
                                        tint = if (searchFocused) TvHighlightOrange else Color.White.copy(alpha = 0.65f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Box(
                                        modifier = Modifier.weight(1f),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        if (avatarSearchQuery.isEmpty()) {
                                            Text(
                                                text = "Search character online or paste image URL...",
                                                fontSize = 13.sp,
                                                color = Color.White.copy(alpha = 0.45f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        BasicTextField(
                                            value = avatarSearchQuery,
                                            onValueChange = { avatarSearchQuery = it },
                                            singleLine = true,
                                            textStyle = TextStyle(
                                                color = Color.White,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.Medium
                                            ),
                                            cursorBrush = SolidColor(TvHighlightOrange),
                                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                            keyboardActions = KeyboardActions(
                                                onSearch = {
                                                    keyboardController?.hide()
                                                    triggerAvatarSearch(avatarSearchQuery)
                                                },
                                                onDone = {
                                                    keyboardController?.hide()
                                                    triggerAvatarSearch(avatarSearchQuery)
                                                }
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .focusRequester(searchInputFocusRequester)
                                                .onFocusChanged { searchFocused = it.isFocused }
                                                .onPreviewKeyEvent { event ->
                                                    if (event.type == KeyEventType.KeyUp &&
                                                        (event.key == Key.Enter || event.key == Key.NumPadEnter)
                                                    ) {
                                                        keyboardController?.hide()
                                                        triggerAvatarSearch(avatarSearchQuery)
                                                        true
                                                    } else {
                                                        false
                                                    }
                                                }
                                        )
                                    }
                                    if (avatarSearchQuery.isNotEmpty()) {
                                        Box(
                                            modifier = Modifier
                                                .size(24.dp)
                                                .tvFocusable(
                                                    shape = CircleShape,
                                                    focusedBorderColor = Color.White,
                                                    focusedBackground = Color.White.copy(alpha = 0.16f),
                                                    unfocusedBackground = Color.Transparent,
                                                    onClick = {
                                                        avatarSearchQuery = ""
                                                        onlineAvatars = emptyList()
                                                        searchError = null
                                                    }
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Close,
                                                contentDescription = "Clear",
                                                tint = Color.White.copy(alpha = 0.75f),
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                }

                                Box(
                                    modifier = Modifier
                                        .height(44.dp)
                                        .tvFocusable(
                                            shape = RoundedCornerShape(12.dp),
                                            focusedScale = 1.04f,
                                            focusedBorderColor = Color.White,
                                            focusedBackground = TvHighlightOrange,
                                            unfocusedBackground = Color(0xFF1F222A),
                                            onClick = {
                                                keyboardController?.hide()
                                                triggerAvatarSearch(avatarSearchQuery)
                                            }
                                        )
                                        .padding(horizontal = 16.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (isSearchingAvatars) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                            color = Color.White
                                        )
                                    } else {
                                        Text(
                                            text = "Search",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White
                                        )
                                    }
                                }
                            }

                            // Quick Online Search Chips
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(TvAvatarQuickChips, key = { it }) { chip ->
                                    Box(
                                        modifier = Modifier
                                            .tvFocusable(
                                                shape = CircleShape,
                                                focusedScale = 1.05f,
                                                focusedBorderColor = TvHighlightOrange,
                                                focusedBackground = TvHighlightOrange,
                                                unfocusedBackground = Color(0xFF181A20),
                                                onClick = {
                                                    avatarSearchQuery = chip
                                                    triggerAvatarSearch(chip)
                                                }
                                            )
                                            .padding(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = chip,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color.White
                                        )
                                    }
                                }
                            }

                            if (!searchError.isNullOrBlank()) {
                                Text(
                                    text = searchError.orEmpty(),
                                    fontSize = 12.sp,
                                    color = Color(0xFFFB7185)
                                )
                            }

                            // Categorized Circular Avatars matching IMG_20261129_194856_fc8513e1.jpg
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                contentPadding = PaddingValues(bottom = 24.dp),
                                verticalArrangement = Arrangement.spacedBy(18.dp)
                            ) {
                                if (onlineAvatars.isNotEmpty()) {
                                    item(key = "cat_online_results") {
                                        TvAvatarCategorySection(
                                            title = "Online Search Results (${onlineAvatars.size})",
                                            avatars = onlineAvatars,
                                            selectedUrl = draftAvatarUrl,
                                            onSelectAvatar = { item -> selectAndDownloadAvatar(item.imageUrl) }
                                        )
                                    }
                                }

                                items(TvAvatarCategories, key = { it.title }) { category ->
                                    TvAvatarCategorySection(
                                        title = "${category.title} (${category.avatars.size})",
                                        avatars = category.avatars,
                                        selectedUrl = draftAvatarUrl,
                                        onSelectAvatar = { item -> selectAndDownloadAvatar(item.imageUrl) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showNameDialog) {
            TvProfileNameDialog(
                initialName = draftName,
                onSave = { newName ->
                    draftName = newName.trim().ifBlank { "Profile" }
                    showNameDialog = false
                },
                onDismiss = { showNameDialog = false }
            )
        }
    }
}

@Composable
private fun TvPreferenceMenuRow(
    title: String,
    trailingValue: String,
    trailingColorSwatch: Color? = null,
    isDestructive: Boolean = false,
    focusRequester: FocusRequester? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var focused by remember { mutableStateOf(false) }
    val textColor = when {
        focused -> Color(0xFF111111)
        isDestructive -> Color(0xFFFB7185)
        else -> Color.White
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(54.dp)
            .onFocusChanged { focused = it.isFocused || it.hasFocus }
            .tvFocusable(
                shape = RoundedCornerShape(4.dp),
                focusedScale = 1.01f,
                focusedBorderColor = if (isDestructive) Color(0xFFFB7185) else Color.White,
                unfocusedBorderColor = Color.Transparent,
                focusedBackground = if (isDestructive) Color(0xFFEF4444) else TvHighlightOrange,
                unfocusedBackground = Color(0xFF1A1B1E),
                focusRequester = focusRequester,
                onFocused = { focused = true },
                onClick = onClick
            )
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = textColor
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (trailingColorSwatch != null) {
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(trailingColorSwatch)
                        .border(1.dp, Color.White.copy(alpha = 0.7f), CircleShape)
                )
            }
            Text(
                text = trailingValue,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = if (focused) Color(0xFF111111).copy(alpha = 0.82f) else Color.White.copy(alpha = 0.72f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun TvAvatarCategorySection(
    title: String,
    avatars: List<OnlineAvatarResult>,
    selectedUrl: String?,
    onSelectAvatar: (OnlineAvatarResult) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = title,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 4.dp)
        ) {
            items(avatars, key = { it.id }) { item ->
                val isSelected = selectedUrl == item.imageUrl
                var focused by remember { mutableStateOf(false) }
                val req = rememberKestrelImageRequest(item.imageUrl, emptyMap(), 220, 220)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.width(92.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(86.dp)
                            .onFocusChanged { focused = it.isFocused || it.hasFocus }
                            .tvFocusable(
                                shape = CircleShape,
                                focusedScale = 1.09f,
                                focusedBorderColor = TvHighlightOrange,
                                unfocusedBorderColor = if (isSelected) Color.White else Color.White.copy(alpha = 0.14f),
                                focusedBackground = Color(0xFF1A1C22),
                                unfocusedBackground = Color(0xFF1A1C22),
                                onFocused = { focused = true },
                                onClick = { onSelectAvatar(item) }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (req != null) {
                            AsyncImage(
                                model = req,
                                contentDescription = item.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                            )
                        }
                    }
                    Text(
                        text = item.name,
                        fontSize = 11.sp,
                        fontWeight = if (focused || isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = if (focused || isSelected) TvHighlightOrange else Color.White.copy(alpha = 0.7f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun TvProfileNameDialog(
    initialName: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var nameInput by remember(initialName) { mutableStateOf(initialName) }
    val nameInputFocus = remember { FocusRequester() }
    TvModalFocusScope(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.78f)),
        initialFocus = nameInputFocus,
        contentAlignment = Alignment.Center,
        onDismissRequest = onDismiss
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.45f)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF17191F))
                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(18.dp))
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "Edit Profile Name",
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
            OutlinedTextField(
                value = nameInput,
                onValueChange = { nameInput = it },
                singleLine = true,
                placeholder = { Text("Enter name...", color = Color.White.copy(alpha = 0.45f)) },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = TvHighlightOrange,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.25f),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    cursorColor = TvHighlightOrange
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onSave(nameInput) }),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(nameInputFocus)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .tvFocusable(
                            shape = RoundedCornerShape(8.dp),
                            focusedBorderColor = Color.White,
                            focusedBackground = Color.White.copy(alpha = 0.14f),
                            unfocusedBackground = Color(0xFF23262E),
                            onClick = onDismiss
                        )
                        .padding(horizontal = 18.dp, vertical = 10.dp)
                ) {
                    Text("Cancel", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                }
                Spacer(modifier = Modifier.width(12.dp))
                Box(
                    modifier = Modifier
                        .tvFocusable(
                            shape = RoundedCornerShape(8.dp),
                            focusedBorderColor = Color.White,
                            focusedBackground = TvHighlightOrange,
                            unfocusedBackground = TvHighlightOrange,
                            onClick = { onSave(nameInput) }
                        )
                        .padding(horizontal = 20.dp, vertical = 10.dp)
                ) {
                    Text("Save", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                }
            }
        }
    }
}
