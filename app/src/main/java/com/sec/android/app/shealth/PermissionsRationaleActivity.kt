package com.sec.android.app.shealth

import android.app.Activity
import android.os.Bundle
import android.widget.TextView

class PermissionsRationaleActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(TextView(this).apply {
            text = "Fit needs permission to read and write step records in Health Connect."
            textSize = 18f
            setPadding(32, 32, 32, 32)
        })
    }
}
