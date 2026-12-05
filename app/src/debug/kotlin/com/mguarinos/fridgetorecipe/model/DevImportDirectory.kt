package com.mguarinos.fridgetorecipe.model

import android.content.Context
import java.io.File

/** Fill it with `adb push <file> /sdcard/Android/data/<package>/files/models/`. */
fun devImportDirectory(context: Context): File? = context.getExternalFilesDir("models")
