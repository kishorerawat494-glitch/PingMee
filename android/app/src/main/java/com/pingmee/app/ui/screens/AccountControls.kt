package com.pingmee.app.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pingmee.app.R
import com.pingmee.app.ui.NativeRoot
import com.pingmee.app.ui.data.AccountScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class ProfilePhotoUi(
    val bitmap: ImageBitmap? = null,
    val pending: Boolean = false,
    val hasImage: Boolean = false,
    val error: String? = null
)

internal val LocalProfilePhoto = compositionLocalOf { ProfilePhotoUi() }

@Composable
internal fun observeProfilePhoto(scope: AccountScope?, model: NativeRoot.Model): ProfilePhotoUi = key(scope) {
    val snapshot by model.photo.collectAsStateWithLifecycle()
    val state = snapshot.takeIf { scope != null && model.isProfilePhotoScope(scope) }
    LaunchedEffect(scope) { if (scope != null) model.profilePhoto("load", scope) }
    val image = state?.image
    val preview by key(image) {
        produceState<PhotoPreview>(if (image == null) PhotoPreview.Empty else PhotoPreview.Loading, image) {
            if (image != null) value = withContext(Dispatchers.Default){decodeProfileImage(image)}
        }
    }
    val failure = if (preview == PhotoPreview.Invalid) stringResource(R.string.pm_photo_unavailable) else null
    ProfilePhotoUi((preview as? PhotoPreview.Ready)?.bitmap, state?.pending == true || preview == PhotoPreview.Loading,
        image != null, state?.error ?: failure)
}

@Composable
internal fun ProfileAvatar(
    email: String,
    size: androidx.compose.ui.unit.Dp,
    background: androidx.compose.ui.graphics.Color,
    ink: androidx.compose.ui.graphics.Color
) {
    val photo = LocalProfilePhoto.current.bitmap
    val context = androidx.compose.ui.platform.LocalContext.current
    val locale = com.pingmee.app.ui.AppLocale.locale(context)
    val initials = remember(email, locale) {
        email.substringBefore('@').split(Regex("[._ -]+")).filter(String::isNotBlank)
            .take(2).joinToString("") { it.take(1) }.uppercase(locale)
    }
    Surface(color = background, shape = CircleShape) {
        Box(Modifier.size(size), contentAlignment = androidx.compose.ui.Alignment.Center) {
            if (photo != null) Image(photo, stringResource(R.string.pm_profile_photo), Modifier.matchParentSize().clip(CircleShape),
                contentScale = ContentScale.Crop)
            else if (initials.isNotBlank()) Text(initials, color = ink, style = MaterialTheme.typography.titleSmall)
            else Icon(androidx.compose.ui.res.painterResource(R.drawable.pm_home_profile), null, Modifier.size(size / 2), tint = ink)
        }
    }
}

private sealed interface PhotoPreview {
    data object Empty : PhotoPreview
    data object Loading : PhotoPreview
    data object Invalid : PhotoPreview
    data class Ready(val bitmap: ImageBitmap) : PhotoPreview
}

private const val MAX_PROFILE_DIMENSION = 4096
private const val PROFILE_PREVIEW_DIMENSION = 512

private fun decodeProfileImage(uri: String): PhotoPreview {
    val source = ProfilePhotoUri.decode(uri) ?: return PhotoPreview.Invalid
    return try {
        val bytes = source.bytes()
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        if (options.outMimeType != source.mime() || options.outWidth !in 1..MAX_PROFILE_DIMENSION ||
            options.outHeight !in 1..MAX_PROFILE_DIMENSION
        ) return PhotoPreview.Invalid
        var sample = 1
        while (maxOf(options.outWidth, options.outHeight) > PROFILE_PREVIEW_DIMENSION * sample) sample *= 2
        options.inJustDecodeBounds = false
        options.inSampleSize = sample
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return PhotoPreview.Invalid
        PhotoPreview.Ready(bmp.asImageBitmap())
    } catch (_: RuntimeException) {
        PhotoPreview.Invalid
    }
}
