package com.chenghuang.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.chenghuang.util.ImageCompressor

class ImagePickerActions(
    val launchGallery: () -> Unit,
    val launchCamera: () -> Unit,
)

/** 相册多选（最多 9 张）与系统相机拍照（通过 FileProvider 输出到缓存目录）。 */
@Composable
fun rememberImagePicker(onImages: (List<Uri>) -> Unit): ImagePickerActions {
    val context = LocalContext.current
    var cameraUri by remember { mutableStateOf<Uri?>(null) }

    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(9),
    ) { uris ->
        if (uris.isNotEmpty()) onImages(uris)
    }
    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture(),
    ) { success ->
        val uri = cameraUri
        if (success && uri != null) onImages(listOf(uri))
    }

    return ImagePickerActions(
        launchGallery = {
            runCatching {
                galleryLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
            }
        },
        launchCamera = {
            runCatching {
                val file = ImageCompressor.newCameraFile(context)
                val uri = ImageCompressor.uriForFile(context, file)
                cameraUri = uri
                cameraLauncher.launch(uri)
            }
        },
    )
}
