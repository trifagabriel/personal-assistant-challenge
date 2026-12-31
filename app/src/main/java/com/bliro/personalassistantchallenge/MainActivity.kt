package com.bliro.personalassistantchallenge

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.bliro.personalassistantchallenge.ui.memos.MemoListRoute
import com.bliro.personalassistantchallenge.ui.theme.PersonalAssistantChallengeTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PersonalAssistantChallengeTheme {
                MemoListRoute()
            }
        }
    }
}
