package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.example.data.firebase.NotificationChannels
import com.example.data.firebase.configureAppCheck
import com.example.ui.CollTalkRoot

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        configureAppCheck(this, intent)
        NotificationChannels.ensureCreated(this)
        setContent {
            CollTalkRoot()
        }
    }
}
