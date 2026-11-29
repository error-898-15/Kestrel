// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.app.navigation

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.view.ViewGroup
import android.view.WindowManager
import androidx.core.view.WindowCompat
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kestrel.core.designsystem.KestrelTheme
import com.kestrel.core.designsystem.ProfileAvatarBadge
import com.kestrel.core.network.AvatarSearchClient
import com.kestrel.core.network.OnlineAvatarResult
import com.kestrel.domain.model.UserProfile
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

private val AvatarColorPalette = listOf(
    0xFF1976D2L,
    0xFF7C3AEDL,
    0xFF0D9488L,
    0xFFDC2626L,
    0xFFD97706L,
    0xFF2563EBL
)

private val PresetCharacterAvatars = listOf(
    OnlineAvatarResult("gojo", "Satoru Gojo", "https://cdn.myanimelist.net/images/characters/15/422168.jpg"),
    OnlineAvatarResult("levi", "Levi Ackerman", "https://cdn.myanimelist.net/images/characters/2/241413.jpg"),
    OnlineAvatarResult("luffy", "Monkey D. Luffy", "https://cdn.myanimelist.net/images/characters/9/310307.jpg"),
    OnlineAvatarResult("zoro", "Roronoa Zoro", "https://cdn.myanimelist.net/images/characters/3/100534.jpg"),
    OnlineAvatarResult("killua", "Killua Zoldyck", "https://cdn.myanimelist.net/images/characters/2/327920.jpg"),
    OnlineAvatarResult("eren", "Eren Yeager", "https://cdn.myanimelist.net/images/characters/10/216895.jpg"),
    OnlineAvatarResult("naruto", "Naruto Uzumaki", "https://cdn.myanimelist.net/images/characters/2/284121.jpg"),
    OnlineAvatarResult("kaneki", "Ken Kaneki", "https://cdn.myanimelist.net/images/characters/15/307255.jpg"),
    OnlineAvatarResult("lelouch", "Lelouch Lamperouge", "https://cdn.myanimelist.net/images/characters/8/406163.jpg"),
    OnlineAvatarResult("emilia", "Emilia", "https://cdn.myanimelist.net/images/characters/16/305166.jpg"),
    OnlineAvatarResult("l_lawliet", "L Lawliet", "https://cdn.myanimelist.net/images/characters/10/249647.jpg"),
    OnlineAvatarResult("mikasa", "Mikasa Ackerman", "https://cdn.myanimelist.net/images/characters/9/215563.jpg"),
    OnlineAvatarResult("mikey", "Manjirou Sano", "https://cdn.myanimelist.net/images/characters/14/440129.jpg")
)

private val QuickAvatarChips = listOf("Gojo", "Zoro", "Naruto", "Sukuna", "Luffy", "Batman")

@Composable
fun ProfileManagementDialog(
    profiles: List<UserProfile>,
    activeProfileId: String,
    okHttpClient: OkHttpClient,
    onSelectProfile: (String) -> Unit,
    onAddProfile: (name: String, avatarColorHex: Long, avatarUrl: String?) -> Unit,
    onUpdateProfile: (id: String, name: String, avatarColorHex: Long, avatarUrl: String?) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var editingProfile by remember { mutableStateOf<UserProfile?>(null) }

    val currentEditing = editingProfile
    if (currentEditing != null) {
        // Edit screen is a true full-screen, edge-to-edge window so nothing from the
        // app behind it (status bar / navigation bar areas) shows through.
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false
            )
        ) {
            FullScreenDialogWindowEffect()
            EditProfileScreenContent(
                profile = currentEditing,
                okHttpClient = okHttpClient,
                onBack = { editingProfile = null },
                onSave = { updatedName, updatedColor, updatedUrl ->
                    onUpdateProfile(currentEditing.id, updatedName, updatedColor, updatedUrl)
                    editingProfile = null
                }
            )
        }
    } else {
        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            SwitchProfileContent(
                profiles = profiles,
                activeProfileId = activeProfileId,
                onSelectProfile = {
                    onSelectProfile(it)
                    onDismiss()
                },
                onEditProfile = { editingProfile = it },
                onAddProfile = onAddProfile,
                onDeleteProfile = onDeleteProfile,
                onDismiss = onDismiss
            )
        }
    }
}

/**
 * Makes the hosting dialog window cover the whole screen (including behind the system bars
 * and display cutout) with no dim layer, so the page looks like a real full-screen route.
 */
@Suppress("DEPRECATION")
@Composable
private fun FullScreenDialogWindowEffect() {
    val view = LocalView.current
    SideEffect {
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
        window.setLayout(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.setBackgroundDrawable(ColorDrawable(android.graphics.Color.TRANSPARENT))
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.also {
                it.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
    }
}

@Composable
private fun SwitchProfileContent(
    profiles: List<UserProfile>,
    activeProfileId: String,
    onSelectProfile: (String) -> Unit,
    onEditProfile: (UserProfile) -> Unit,
    onAddProfile: (name: String, avatarColorHex: Long, avatarUrl: String?) -> Unit,
    onDeleteProfile: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = KestrelTheme.colors
    var newName by remember { mutableStateOf("") }
    var newColorHex by remember { mutableLongStateOf(AvatarColorPalette.first()) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.78f))
            .clickable(onClick = onDismiss)
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = false) {}
                .border(1.dp, colors.borderSubtle, RoundedCornerShape(26.dp)),
            shape = RoundedCornerShape(26.dp),
            color = colors.surfaceLow
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Switch Profile",
                            color = colors.textPrimary,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Select a profile or tap Edit to customize name & avatar",
                            color = colors.textSecondary,
                            fontSize = 12.sp
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(colors.surface)
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Close",
                            tint = colors.textPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    profiles.forEach { profile ->
                        val active = profile.id == activeProfileId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(if (active) colors.accentDim else colors.surface)
                                .border(
                                    1.dp,
                                    if (active) colors.accentBorder else colors.borderSubtle,
                                    RoundedCornerShape(18.dp)
                                )
                                .clickable { onSelectProfile(profile.id) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            ProfileAvatarBadge(
                                name = profile.name,
                                avatarUrl = profile.avatarUrl,
                                avatarColorHex = profile.avatarColorHex,
                                size = 44.dp
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = profile.name,
                                        color = colors.textPrimary,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (active) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(colors.accent)
                                                .padding(horizontal = 6.dp, vertical = 1.dp)
                                        ) {
                                            Text(
                                                text = "Active",
                                                color = colors.onAccent,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Black
                                            )
                                        }
                                    }
                                }
                                Text(
                                    text = profile.subtitle,
                                    color = colors.textSecondary,
                                    fontSize = 12.sp,
                                    maxLines = 1
                                )
                            }

                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(colors.surfaceHigh)
                                    .clickable { onEditProfile(profile) }
                                    .padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Edit,
                                    contentDescription = "Edit ${profile.name}",
                                    tint = colors.textPrimary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "Edit",
                                    color = colors.textPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }

                            if (profiles.size > 1) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .clickable { onDeleteProfile(profile.id) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteOutline,
                                        contentDescription = "Delete ${profile.name}",
                                        tint = colors.textSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = colors.borderSubtle)

                Text(
                    text = "Add New Profile",
                    color = colors.textSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        placeholder = { Text("Profile name...") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = colors.textPrimary,
                            unfocusedTextColor = colors.textPrimary,
                            focusedBorderColor = colors.accent,
                            unfocusedBorderColor = colors.borderSubtle,
                            focusedContainerColor = colors.surface,
                            unfocusedContainerColor = colors.surface
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            if (newName.isNotBlank()) {
                                onAddProfile(newName.trim(), newColorHex, null)
                                newName = ""
                            }
                        },
                        enabled = newName.isNotBlank(),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.accent,
                            contentColor = colors.onAccent
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp)
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Add", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    AvatarColorPalette.forEach { hex ->
                        val chosen = hex == newColorHex
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(Color(hex))
                                .then(
                                    if (chosen) Modifier.border(2.dp, colors.accent, CircleShape)
                                    else Modifier
                                )
                                .clickable { newColorHex = hex }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EditProfileScreenContent(
    profile: UserProfile,
    okHttpClient: OkHttpClient,
    onBack: () -> Unit,
    onSave: (name: String, avatarColorHex: Long, avatarUrl: String?) -> Unit
) {
    val colors = KestrelTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var draftName by remember(profile.id) { mutableStateOf(profile.name) }
    var draftAvatarUrl by remember(profile.id) { mutableStateOf(profile.avatarUrl) }
    var draftColorHex by remember(profile.id) { mutableLongStateOf(profile.avatarColorHex) }

    var finderExpanded by remember { mutableStateOf(false) }
    var onlineQuery by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
    var searchResults by remember { mutableStateOf(PresetCharacterAvatars.take(10)) }
    var previewCandidate by remember { mutableStateOf<OnlineAvatarResult?>(null) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { pickedUri ->
        if (pickedUri != null) {
            scope.launch {
                val savedPath = AvatarSearchClient.savePickedImageToInternalStorage(context, pickedUri)
                draftAvatarUrl = savedPath ?: pickedUri.toString()
            }
        }
    }

    val performSearch: (String) -> Unit = { q ->
        val clean = q.trim()
        if (clean.isEmpty()) {
            searchResults = PresetCharacterAvatars.take(10)
        } else {
            scope.launch {
                isSearching = true
                previewCandidate = null
                val fetched = AvatarSearchClient.searchAvatars(okHttpClient, clean)
                searchResults = if (fetched.isNotEmpty()) {
                    fetched
                } else {
                    PresetCharacterAvatars.filter { it.name.contains(clean, ignoreCase = true) }
                        .ifEmpty { PresetCharacterAvatars.take(10) }
                }
                if (clean.startsWith("http", ignoreCase = true) && fetched.size == 1) {
                    previewCandidate = fetched.first()
                }
                isSearching = false
            }
        }
    }

    val draftInitial = draftName.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "G"
    val accentColor = colors.accent

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.canvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(colors.surface)
                    .border(1.dp, colors.borderSubtle, CircleShape)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "Back",
                    tint = colors.textPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Text(
                text = "Edit profile",
                color = colors.textPrimary,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            ProfileAvatarBadge(
                name = draftName,
                avatarUrl = draftAvatarUrl,
                avatarColorHex = draftColorHex,
                size = 58.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = draftName.trim().ifEmpty { "Guest" },
                    color = colors.textPrimary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = profile.subtitle,
                    color = colors.textSecondary,
                    fontSize = 13.sp
                )
            }
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable { finderExpanded = !finderExpanded },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Edit,
                    contentDescription = "Find online",
                    tint = colors.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(colors.surfaceLow)
                .border(1.dp, colors.borderSubtle, RoundedCornerShape(24.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Display name",
                    color = colors.textSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
                OutlinedTextField(
                    value = draftName,
                    onValueChange = { draftName = it },
                    placeholder = { Text("Enter name...") },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary,
                        focusedBorderColor = accentColor,
                        unfocusedBorderColor = colors.borderSubtle,
                        focusedContainerColor = colors.surface,
                        unfocusedContainerColor = colors.surface
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Choose avatar",
                    color = colors.textSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )

                val gridItems: List<OnlineAvatarResult?> = PresetCharacterAvatars + listOf(null)
                val rows = gridItems.chunked(6)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    rows.forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            for (col in 0 until 6) {
                                val entry = rowItems.getOrNull(col)
                                if (col >= rowItems.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                } else if (entry == null) {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .aspectRatio(1f)
                                            .clip(CircleShape)
                                            .background(if (finderExpanded) colors.accentDim else colors.surface)
                                            .drawBehind {
                                                drawCircle(
                                                    color = if (finderExpanded) accentColor else Color.White.copy(alpha = 0.32f),
                                                    style = Stroke(
                                                        width = 3f,
                                                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f)
                                                    )
                                                )
                                            }
                                            .clickable { finderExpanded = !finderExpanded },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Edit,
                                            contentDescription = "Find Avatar Online",
                                            tint = if (finderExpanded) accentColor else Color.White.copy(alpha = 0.8f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                } else {
                                    val selected = draftAvatarUrl == entry.imageUrl
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .aspectRatio(1f)
                                            .clip(CircleShape)
                                            .border(
                                                width = if (selected) 2.5.dp else 1.dp,
                                                color = if (selected) accentColor else colors.borderSubtle,
                                                shape = CircleShape
                                            )
                                            .clickable { draftAvatarUrl = entry.imageUrl },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        ProfileAvatarBadge(
                                            name = entry.name,
                                            avatarUrl = entry.imageUrl,
                                            avatarColorHex = draftColorHex,
                                            size = 52.dp,
                                            borderColor = Color.Transparent,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        photoPickerLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accentColor,
                        contentColor = colors.onAccent
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp)
                ) {
                    Text(
                        text = "Upload from device",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Button(
                    onClick = { finderExpanded = !finderExpanded },
                    modifier = Modifier
                        .weight(1f)
                        .height(42.dp),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.surfaceHigh,
                        contentColor = colors.textPrimary
                    ),
                    contentPadding = PaddingValues(horizontal = 10.dp)
                ) {
                    Text(
                        text = if (finderExpanded) "Close finder" else "Find online",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Reset Initial ($draftInitial)",
                    color = colors.textSecondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { draftAvatarUrl = null }
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                )
                if (draftAvatarUrl == null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AvatarColorPalette.forEach { hex ->
                            val selected = hex == draftColorHex
                            Box(
                                modifier = Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(Color(hex))
                                    .then(
                                        if (selected) Modifier.border(2.dp, accentColor, CircleShape)
                                        else Modifier
                                    )
                                    .clickable { draftColorHex = hex }
                            )
                        }
                    }
                }
            }

            if (finderExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(colors.surface)
                        .border(1.dp, colors.borderSubtle, RoundedCornerShape(20.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Find Avatar Online",
                            color = colors.textPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .clickable { finderExpanded = false },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = "Close finder",
                                tint = colors.textSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = onlineQuery,
                            onValueChange = { onlineQuery = it },
                            placeholder = { Text("Character or image URL", fontSize = 12.sp) },
                            singleLine = true,
                            shape = CircleShape,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = colors.textPrimary,
                                unfocusedTextColor = colors.textPrimary,
                                focusedBorderColor = accentColor,
                                unfocusedBorderColor = colors.borderSubtle,
                                focusedContainerColor = colors.canvas,
                                unfocusedContainerColor = colors.canvas
                            ),
                            modifier = Modifier.weight(1f)
                        )

                        Button(
                            onClick = { performSearch(onlineQuery) },
                            enabled = !isSearching,
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = accentColor,
                                contentColor = colors.onAccent
                            ),
                            modifier = Modifier.height(48.dp)
                        ) {
                            if (isSearching) {
                                CircularProgressIndicator(
                                    color = colors.onAccent,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                            } else {
                                Text("Search", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        QuickAvatarChips.forEach { chip ->
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(colors.surfaceHigh)
                                    .clickable {
                                        onlineQuery = chip
                                        performSearch(chip)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Text(
                                    text = chip,
                                    color = colors.textPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }

                    previewCandidate?.let { candidate ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(colors.canvas)
                                .border(1.dp, colors.borderSubtle, RoundedCornerShape(16.dp))
                                .padding(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Preview Selected Image",
                                color = colors.textSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                            ProfileAvatarBadge(
                                name = candidate.name,
                                avatarUrl = candidate.imageUrl,
                                avatarColorHex = draftColorHex,
                                size = 72.dp,
                                borderColor = accentColor
                            )
                            Text(
                                text = candidate.name,
                                color = colors.textPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { previewCandidate = null },
                                    modifier = Modifier.weight(1f),
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colors.surfaceHigh,
                                        contentColor = colors.textPrimary
                                    )
                                ) {
                                    Text("Cancel", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                                Button(
                                    onClick = {
                                        draftAvatarUrl = candidate.imageUrl
                                        previewCandidate = null
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = accentColor,
                                        contentColor = colors.onAccent
                                    )
                                ) {
                                    Text("Use Avatar", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    Text(
                        text = "Results (tap to preview)",
                        color = colors.textSecondary,
                        fontSize = 11.sp
                    )

                    val resultRows = searchResults.take(10).chunked(5)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        resultRows.forEach { rRow ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                for (col in 0 until 5) {
                                    val res = rRow.getOrNull(col)
                                    if (res == null) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    } else {
                                        val isPreviewing = previewCandidate?.id == res.id
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .aspectRatio(1f)
                                                .clip(CircleShape)
                                                .border(
                                                    width = if (isPreviewing) 2.5.dp else 1.dp,
                                                    color = if (isPreviewing) accentColor else colors.borderSubtle,
                                                    shape = CircleShape
                                                )
                                                .clickable { previewCandidate = res },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            ProfileAvatarBadge(
                                                name = res.name,
                                                avatarUrl = res.imageUrl,
                                                avatarColorHex = draftColorHex,
                                                size = 56.dp,
                                                borderColor = Color.Transparent,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Button(
                onClick = {
                    val clean = draftName.trim().ifEmpty { "Guest" }
                    onSave(clean, draftColorHex, draftAvatarUrl)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = accentColor,
                    contentColor = colors.onAccent
                )
            ) {
                Text("Save", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        }
    }
}
