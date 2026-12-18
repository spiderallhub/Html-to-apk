package com.studio.studiosampleapp

import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private var tapCount = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val titleText = findViewById<TextView>(R.id.statusText)
        val actionButton = findViewById<Button>(R.id.actionButton)

        actionButton.setOnClickListener {
            tapCount++
            titleText.text = "Built with Cloud Android Studio\nTaps: $tapCount"
        }
    }
}
