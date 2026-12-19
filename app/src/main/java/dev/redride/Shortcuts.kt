package dev.redride

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.*
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.widget.RemoteViews
import androidx.core.service.quicksettings.TileServiceCompat
import androidx.core.service.quicksettings.PendingIntentActivityWrapper

// Adapted from Joyride StartWidget and StartTile. Only a manual start can read a screen.
class StartWidget:AppWidgetProvider() {
    companion object {
        internal fun start(ctx:Context)=PendingIntentActivityWrapper(ctx,0,
            Intent(ctx,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),0,false)
        internal fun refresh(ctx:Context) {
            runCatching {
                val name=ComponentName(ctx,StartWidget::class.java)
                val live=RideControls.running
                val tap=if(live) PendingIntent.getBroadcast(ctx,1,Intent(ctx,StartWidget::class.java)
                    .setAction("dev.redride.END"),PendingIntent.FLAG_IMMUTABLE) else start(ctx).pendingIntent
                val view=RemoteViews(ctx.packageName,R.layout.start_widget).apply {
                    setOnClickPendingIntent(R.id.widget_start,tap)
                    setContentDescription(R.id.widget_start,if(live) "Stop ride" else "Open RED RIDE")
                    setImageViewResource(R.id.widget_image,if(live) R.drawable.stop else R.drawable.cursor)
                }
                AppWidgetManager.getInstance(ctx).updateAppWidget(name,view)
                TileService.requestListeningState(ctx,ComponentName(ctx,StartTile::class.java))
            }
        }
    }
    override fun onReceive(ctx:Context,intent:Intent) {
        if(intent.action=="dev.redride.END") {
            RideControls.instance?.stopRide()
            refresh(ctx)
        } else super.onReceive(ctx,intent)
    }
    override fun onUpdate(ctx:Context,manager:AppWidgetManager,ids:IntArray)=refresh(ctx)
}
class StartTile:TileService() {
    override fun onStartListening(){
        super.onStartListening()
        val tile=qsTile ?: return
        val live=RideControls.running
        tile.state=if(live) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.subtitle=if(live) "Stop ride" else "Open assistant"
        tile.updateTile()
    }
    override fun onClick(){
        if(RideControls.running){ RideControls.instance?.stopRide(); onStartListening() }
        else if(qsTile?.state==Tile.STATE_ACTIVE) onStartListening()
        else if(isLocked) unlockAndRun { launch() }
        else launch()
    }
    private fun launch()=TileServiceCompat.startActivityAndCollapse(this,StartWidget.start(this))
}
