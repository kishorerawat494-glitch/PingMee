package com.pingmee.app.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pingmee.app.R
import com.pingmee.app.ui.NativeRoot
import com.pingmee.app.ui.data.AccountScope
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class FamilyImage(val digest: ByteArray, val bitmap: ImageBitmap)

@Composable internal fun rememberFamilyImage(
    scope: AccountScope?, group: String, member: String?, revision: Long, model: NativeRoot.Model
): ImageBitmap? = key(scope, group, member) {
    // Keep the bitmap on a same-image refresh; isolate photos by account, group and member.
    val image by produceState<FamilyImage?>(null, revision) {
        val previous = value
        val bytes = scope?.let { model.familyMedia(it, group, member) }
        value = bytes?.let { withContext(Dispatchers.Default) {
            try {
                val digest = MessageDigest.getInstance("SHA-256").digest(it)
                if (previous != null && digest.contentEquals(previous.digest)) previous
                else decodeFamilyImage(it, member != null)?.let { bitmap -> FamilyImage(digest, bitmap) }
            } catch (e: IllegalArgumentException) { null }
        } }
    }
    image?.bitmap
}

@Composable private fun Modifier.familyPhotoFade(bitmap: ImageBitmap): Modifier {
    val opacity = remember(bitmap) { Animatable(0f) }
    LaunchedEffect(bitmap) {
        opacity.animateTo(1f, tween(durationMillis = 240, easing = LinearOutSlowInEasing))
    }
    return graphicsLayer { alpha = opacity.value }
}

private fun decodeFamilyImage(bytes: ByteArray, avatar: Boolean): ImageBitmap? {
    if (bytes.size !in 16..262144) return null
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    val mime = if (avatar) "image/jpeg" else "image/webp"
    if (options.outMimeType != mime || options.outWidth !in 1..4096 || options.outHeight !in 1..4096) return null
    var sample = 1
    val maxEdge = if (avatar) 256 else 1024
    while (maxOf(options.outWidth, options.outHeight) > maxEdge * sample) sample *= 2
    options.inSampleSize = sample
    options.inJustDecodeBounds = false
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
}

@Composable internal fun FamilyCover(
    bitmap: ImageBitmap?, palette: HomePalette, canEdit: Boolean, busy: Boolean, edit: () -> Unit
) {
    // Use the photo's proportions without covering any part of its frame.
    val photoRatio = bitmap?.let { it.width.toFloat() / it.height } ?: (16f / 9f)
    Surface(shape = RoundedCornerShape(22.dp), color = palette.paper) {
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp).heightIn(min = 46.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.pm_family_photo), Modifier.weight(1f), fontFamily = homeTitle,
                    style = MaterialTheme.typography.titleLarge, color = palette.ink)
                if (canEdit) IconButton(onClick = edit, enabled = !busy) {
                    Icon(painterResource(R.drawable.pm_profile_camera), stringResource(R.string.pm_family_photo_change),
                        tint = palette.violet)
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 8.dp)) {
                val coverHeight = (maxWidth / photoRatio).coerceIn(100.dp, 420.dp)
                Box(Modifier.fillMaxWidth().height(coverHeight), contentAlignment = Alignment.Center) {
                    Box(Modifier.matchParentSize().clip(RoundedCornerShape(16.dp))
                        .background(Brush.linearGradient(listOf(palette.lilac, palette.paper))))
                    if (bitmap != null) Image(bitmap, stringResource(R.string.pm_family_photo),
                        Modifier.matchParentSize().familyPhotoFade(bitmap), contentScale = ContentScale.Fit)
                    else Icon(painterResource(R.drawable.pm_nav_family), stringResource(R.string.pm_family_photo_default),
                        Modifier.size(52.dp), tint = palette.violet)
                    if (busy) LinearProgressIndicator(Modifier.align(Alignment.BottomCenter).fillMaxWidth(), color = palette.violet)
                }
            }
        }
    }
}

@Composable internal fun FamilyAvatar(bitmap: ImageBitmap?, name: String, palette: HomePalette, isGroup: Boolean = false) {
    val initials = remember(name) { name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }.take(2)
        .joinToString("") { it.take(1) } }
    val shape = if (isGroup) RoundedCornerShape(12.dp) else CircleShape
    Surface(shape = shape, color = palette.lilac) {
        Box(Modifier.size(if (isGroup) 52.dp else 40.dp), contentAlignment = Alignment.Center) {
            if (bitmap != null) Image(bitmap, null,
                (if (isGroup) Modifier.matchParentSize().padding(3.dp) else Modifier.matchParentSize().clip(shape))
                    .familyPhotoFade(bitmap),
                contentScale = if (isGroup) ContentScale.Fit else ContentScale.Crop)
            else if (!isGroup && initials.isNotEmpty()) Text(initials.uppercase(), color = palette.violet,
                style = MaterialTheme.typography.labelLarge)
            else Icon(painterResource(if (isGroup) R.drawable.pm_nav_family else R.drawable.pm_home_profile), null,
                Modifier.size(25.dp), tint = palette.violet)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun FamilyPhotoSheet(hasPhoto: Boolean, busy: Boolean, palette: HomePalette, dismiss: () -> Unit,
    choose: () -> Unit, remove: () -> Unit) {
    ModalBottomSheet(onDismissRequest = dismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = palette.paper, contentColor = palette.ink) {
        Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.pm_family_photo), fontFamily = homeTitle, style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.pm_family_photo_owner), color = palette.quiet)
            OutlinedButton(onClick = choose, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Icon(painterResource(R.drawable.pm_profile_camera), null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.pm_photo_choose))
            }
            if (hasPhoto) {
                TextButton(onClick = remove, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.pm_photo_remove), color = MaterialTheme.colorScheme.error)
                }
                Text(stringResource(R.string.pm_family_photo_default), color = palette.quiet,
                    style = MaterialTheme.typography.bodySmall)
            }
            FilledTonalButton(onClick = dismiss, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.pm_cancel))
            }
        }
    }
}
