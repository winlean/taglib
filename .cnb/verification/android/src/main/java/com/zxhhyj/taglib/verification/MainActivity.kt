package com.zxhhyj.taglib.verification

import android.app.Activity
import android.os.Bundle
import android.widget.TextView
import com.zxhhyj.taglib.TagLib

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(TextView(this).apply {
            text = "TagLib ${TagLib.CORE_VERSION}: read=${TagLib.available}, write=${TagLib.writeAvailable}"
        })
    }
}
