package io.github.tedsluis.opencontrolpixelbuds.app

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.Toast
import dagger.hilt.android.AndroidEntryPoint
import io.github.tedsluis.opencontrolpixelbuds.R
import io.github.tedsluis.opencontrolpixelbuds.domain.AncMode
import io.github.tedsluis.opencontrolpixelbuds.domain.BudsRepository
import io.github.tedsluis.opencontrolpixelbuds.domain.BudsResult
import io.github.tedsluis.opencontrolpixelbuds.domain.ancTileStates
import io.github.tedsluis.opencontrolpixelbuds.domain.currentAncMode
import io.github.tedsluis.opencontrolpixelbuds.ui.ancTileFailureText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/**
 * Fork: Quick Settings tile that toggles Transparency with one tap (Transparency on; tapped again: Noise cancellation),
 * independent of the press-and-hold list. Like [AncTileService] it never opens the session: when not Ready, a tap opens the app.
 */
@AndroidEntryPoint
class TransparencyTileService : TileService() {

    @Inject
    lateinit var repository: BudsRepository

    @Inject
    lateinit var applicationScope: CoroutineScope

    private val listenScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var listenJob: Job? = null

    @Volatile
    private var ready = false

    @Volatile
    private var mode: AncMode? = null

    override fun onStartListening() {
        super.onStartListening()
        listenJob?.cancel()
        listenJob = listenScope.launch {
            ancTileStates(repository.connectionState, repository.currentAncMode(), repository.ancAvailability).collect { state ->
                ready = state.ready
                mode = state.mode
                render()
            }
        }
    }

    override fun onStopListening() {
        listenJob?.cancel()
        listenJob = null
        super.onStopListening()
    }

    override fun onDestroy() {
        listenScope.coroutineContext[Job]?.cancel()
        super.onDestroy()
    }

    override fun onClick() {
        super.onClick()
        if (!ready) {
            val open = PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            startActivityAndCollapse(open)
            return
        }
        val target = if (mode == AncMode.TRANSPARENT) AncMode.ACTIVE else AncMode.TRANSPARENT
        val appContext = applicationContext
        applicationScope.launch {
            val failure = (repository.setAncMode(target) as? BudsResult.Failure)?.error
            if (failure != null) withContext(Dispatchers.Main) { Toast.makeText(appContext, ancTileFailureText(failure), Toast.LENGTH_LONG).show() }
        }
    }

    private fun render() {
        val tile = qsTile ?: return
        tile.label = "Transparency"
        tile.icon = Icon.createWithResource(this, R.drawable.ic_anc_tile)
        tile.subtitle = if (!ready) "Open the app" else if (mode == AncMode.TRANSPARENT) "On" else "Off"
        tile.state = if (ready && mode == AncMode.TRANSPARENT) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.updateTile()
    }
}
