package com.deniscerri.ytdl.util

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity

class ThemeUtilAppCompatTestActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        ThemeUtil.updateTheme(this)
        super.onCreate(savedInstanceState)
    }
}
