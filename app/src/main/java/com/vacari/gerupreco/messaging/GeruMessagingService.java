package com.vacari.gerupreco.messaging;

import androidx.annotation.NonNull;

import com.google.firebase.messaging.FirebaseMessagingService;
import com.google.firebase.messaging.RemoteMessage;
import com.vacari.gerupreco.repository.DeviceRepository;
import com.vacari.gerupreco.util.StringUtil;

import java.util.Map;

/**
 * Recebe os alertas de preco enviados pela rotina agendada.
 *
 * Com o app em segundo plano o proprio sistema desenha a notificacao e este
 * metodo nem e chamado; com o app aberto a entrega vem para ca e o desenho e
 * por nossa conta. Por isso a mensagem carrega titulo e texto nos dois lugares,
 * e a leitura aceita os dois.
 */
public class GeruMessagingService extends FirebaseMessagingService {

    @Override
    public void onMessageReceived(@NonNull RemoteMessage remoteMessage) {
        super.onMessageReceived(remoteMessage);

        Map<String, String> data = remoteMessage.getData();

        if ("despesa".equals(data.get("tipo"))) {
            mostrarDespesa(data.get("evento"), data.get("despesa"), data.get("body"));
            return;
        }

        String title = data.get("title");
        String body = data.get("body");

        if (remoteMessage.getNotification() != null) {
            title = StringUtil.or(remoteMessage.getNotification().getTitle(), title);
            body = StringUtil.or(remoteMessage.getNotification().getBody(), body);
        }

        if (StringUtil.isEmpty(title) && StringUtil.isEmpty(body)) {
            return;
        }

        TrackingNotifier.show(this, title, body,
                data.get(TrackingNotifier.EXTRA_BAR_CODE), data.get(TrackingNotifier.EXTRA_URL));
    }

    public static void canalDespesas(android.content.Context context) {
        var manager = context.getSystemService(android.app.NotificationManager.class);
        manager.createNotificationChannel(new android.app.NotificationChannel(
                "gerusplit_despesas", "Despesas do GeruSplit", android.app.NotificationManager.IMPORTANCE_DEFAULT));
    }

    private void mostrarDespesa(String evento, String despesa, String mensagem) {
        canalDespesas(this);
        var intent = new android.content.Intent(this, com.vacari.gerupreco.activity.MainActivity.class);
        if (despesa != null) intent.putExtra("despesa", despesa).setData(android.net.Uri.parse("gerusplit://despesa/" + despesa));
        var abrir = android.app.PendingIntent.getActivity(this, 0, intent, android.app.PendingIntent.FLAG_IMMUTABLE);
        var notificacao = new androidx.core.app.NotificationCompat.Builder(this, "gerusplit_despesas")
                .setSmallIcon(com.vacari.gerupreco.R.drawable.ic_stat_price_alert)
                .setContentTitle("GeruSplit").setContentText(StringUtil.or(mensagem, "Uma despesa do seu grupo foi atualizada."))
                .setContentIntent(abrir).setAutoCancel(true).build();
        getSystemService(android.app.NotificationManager.class).notify(evento, 0, notificacao);
    }

    /**
     * O token muda sozinho, e um token velho no Firestore vira alerta que nao
     * chega. Reescreve na hora em vez de esperar a proxima abertura do app.
     */
    @Override
    public void onNewToken(@NonNull String token) {
        super.onNewToken(token);
        var auth = com.google.firebase.auth.FirebaseAuth.getInstance();
        if (auth.getCurrentUser() != null) {
            String aparelho = com.vacari.gerupreco.util.DeviceIdentity.id(this);
            com.google.firebase.firestore.FirebaseFirestore.getInstance().collection("despesaAparelhos")
                    .document(aparelho).update("token", token);
        }
        DeviceRepository.register(this, token, device -> {
        });
    }
}
