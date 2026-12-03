package nox.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.lifecycle.Lifecycle

class MainActivity : ComponentActivity() {
    private val model by viewModels<NoxViewModel>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                uri?.let(model::importModel)
            }
            NoxScreen(
                state = model.state,
                select = model::select,
                edit = model::edit,
                send = model::send,
                stop = model::stop,
                chooseFile = { picker.launch(arrayOf("application/octet-stream", "*/*")) }
            )
        }
    }

    override fun onResume() {
        super.onResume()
        model.focus(hasWindowFocus())
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        model.focus(hasFocus && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }

    override fun onPause() {
        model.focus(false)
        super.onPause()
    }

    override fun onStop() {
        model.stop()
        super.onStop()
    }
}
