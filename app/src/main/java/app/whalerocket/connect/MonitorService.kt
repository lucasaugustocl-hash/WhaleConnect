package app.whalerocket.connect

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Serviço em primeiro plano, opcional e desligado por padrão. Enquanto o app está fechado ele segura a
 * conexão com o PC, atualiza os widgets e entrega os alertas. Com o app aberto ele pausa (o app conecta).
 */
class MonitorService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            val store = LocalStore(this)
            store.saveWidgetSettings(store.loadWidgetSettings().copy(keepAlive = false))
            stopSelf()
            return START_NOT_STICKY
        }
        startInForeground()
        if (job?.isActive != true) job = scope.launch { run() }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun startInForeground() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Monitoramento em segundo plano", NotificationManager.IMPORTANCE_MIN))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(
            this, 1, Intent(this, MonitorService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        val n: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_wr_connect)
            .setContentTitle("Whale Rocket Mobile")
            .setContentText("Acompanhando o PC para widgets e alertas")
            .setContentIntent(open)
            .addAction(0, "Parar", stop)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(NOTIF_ID, n)
    }

    private suspend fun run() {
        val local = LocalStore(this)
        val engine = AlertEngine()
        var backoff = 1000L
        while (scope.isActive) {
            if (!local.loadWidgetSettings().keepAlive) { stopSelf(); return }
            if (Foreground.visible) { delay(1000); continue } // o app aberto segura a conexão
            val pcs = SecureStore(this).load()
            val pc = pcs.firstOrNull { it.id == local.loadSelectedPc() } ?: pcs.firstOrNull()
            if (pc == null) { stopSelf(); return }

            val session = scope.launch {
                lastEnd = Net.runSession(pc) { ev -> onEvent(ev, pc, local, engine) }
            }
            while (session.isActive && !Foreground.visible && local.loadWidgetSettings().keepAlive) delay(500)
            session.cancel()
            session.join()
            // Sem conexão: mostra "PC offline" nos widgets assim que o dado ficar velho.
            Widgets.refresh(this, force = true)

            when (val end = lastEnd) {
                is LinkEnd.Refused -> { if (end.code == "unknown_client") stopSelf(); return }
                is LinkEnd.Bye -> { if (end.reason == "revoked") { stopSelf(); return }; delay(8000) }
                else -> { delay(backoff); backoff = (backoff * 2).coerceAtMost(10_000) }
            }
            lastEnd = null
        }
    }

    @Volatile
    private var lastEnd: LinkEnd? = null

    private fun onEvent(ev: LinkEvent, pc: PcRecord, local: LocalStore, engine: AlertEngine) {
        when (ev) {
            is LinkEvent.Snap -> {
                val now = System.currentTimeMillis()
                local.saveWidgetData(WidgetData.from(ev.snapshot, pc.name, now))
                ev.snapshot.theme?.let { local.savePcTheme(it) }
                for (msg in engine.evaluate(ev.snapshot, local.loadAlerts(), now)) Notifier.show(this, msg)
                scope.launch { Widgets.refresh(this@MonitorService) }
            }
            is LinkEvent.Alert -> {
                val st = local.loadAlerts()
                if (!st.enabled || st.pcAlerts) Notifier.show(this, ev.message.ifBlank { "Alerta no PC." })
            }
            else -> Unit
        }
    }

    companion object {
        private const val CHANNEL = "monitor"
        private const val NOTIF_ID = 4701
        private const val ACTION_STOP = "app.whalerocket.connect.STOP"

        /** Liga ou desliga o serviço conforme o ajuste. Só pode ser chamado com o app visível (regra do Android 12+). */
        fun sync(context: Context, enabled: Boolean) {
            val intent = Intent(context, MonitorService::class.java)
            if (enabled) ContextCompat.startForegroundService(context, intent) else context.stopService(intent)
        }
    }
}
