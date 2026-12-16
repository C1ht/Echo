package dev.echo

import android.app.SearchManager
import android.content.Intent
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.*
import androidx.activity.compose.setContent
import dagger.hilt.android.AndroidEntryPoint
import dev.echo.ui.EchoApp
import dev.echo.viewmodel.MainViewModel

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    private val model by viewModels<MainViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { EchoApp(model) }
        if (savedInstanceState == null) handleSearch(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleSearch(intent)
    }

    private fun handleSearch(intent: Intent) {
        if (intent.action == MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
            model.voiceSearch(intent.getStringExtra(SearchManager.QUERY).orEmpty())
    }
}
