package com.ezscan.app.ui.camera

import android.content.Context
import android.util.Size
import androidx.camera.core.ImageCapture
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.core.content.edit

/**
 * [mode] is what the flash does as a photo is taken; [torch] keeps the light on while the
 * camera is showing.
 */
enum class Flash(val label: String, val mode: Int, val torch: Boolean = false) {
    OFF("Off", ImageCapture.FLASH_MODE_OFF),
    /** Fires with every photo, and only then. */
    AUTO("Auto", ImageCapture.FLASH_MODE_ON),
    /** Stays lit from the moment it is chosen. */
    ON("On", ImageCapture.FLASH_MODE_OFF, torch = true),
}

/** The shape of the picture. [portrait] is width divided by height with the phone upright. */
enum class Shape(val label: String, val portrait: Float, val strategy: AspectRatioStrategy) {
    FOUR_THREE("4:3", 3f / 4f, AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY),
    SIXTEEN_NINE("16:9", 9f / 16f, AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY),
}

/** How detailed the photo is, named by its longer side. */
enum class Quality(val label: String, val longSide: Int) {
    HD("HD", 1280),
    FULL_HD("Full HD", 1920),
    UHD_4K("4K UHD", 3840),
}

/**
 * A picture of [shape] near [longSide] pixels. A phone that can't do exactly that size
 * gets the closest one it has.
 */
fun resolutionSelector(shape: Shape, longSide: Int): ResolutionSelector {
    val short = if (shape == Shape.FOUR_THREE) longSide * 3 / 4 else longSide * 9 / 16
    return ResolutionSelector.Builder()
        .setAspectRatioStrategy(shape.strategy)
        // Camera sizes are given in the sensor's own, sideways, direction.
        .setResolutionStrategy(
            ResolutionStrategy(Size(longSide, short), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER),
        )
        .build()
}

data class CameraSettings(
    val flash: Flash = Flash.OFF,
    val shape: Shape = Shape.FOUR_THREE,
    val quality: Quality = Quality.UHD_4K,
)

private const val FILE = "camera"

/** The choices made last time, so they don't have to be made again. */
fun loadCameraSettings(context: Context): CameraSettings {
    val saved = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    val default = CameraSettings()
    return CameraSettings(
        flash = Flash.entries.find { it.name == saved.getString("flash", null) } ?: default.flash,
        shape = Shape.entries.find { it.name == saved.getString("shape", null) } ?: default.shape,
        quality = Quality.entries.find { it.name == saved.getString("quality", null) } ?: default.quality,
    )
}

fun saveCameraSettings(context: Context, settings: CameraSettings) {
    context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit {
        putString("flash", settings.flash.name)
        putString("shape", settings.shape.name)
        putString("quality", settings.quality.name)
    }
}
