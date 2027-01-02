package serverfixes.walkietalkie;

import de.maxhenkel.voicechat.api.ForgeVoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.MicrophonePacketEvent;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** Copies the voice of anyone holding a radio to everyone carrying one on that channel. */
@ForgeVoicechatPlugin
public final class WalkiePlugin implements VoicechatPlugin {
    @Override
    public String getPluginId() {
        return "walkie_talkie";
    }

    @Override
    public void registerEvents(EventRegistration registration) {
        registration.registerEvent(MicrophonePacketEvent.class, WalkiePlugin::transmit);
    }

    private static void transmit(MicrophonePacketEvent event) {
        VoicechatConnection sender = event.getSenderConnection();
        if (sender == null) return;
        var radios = WalkieTalkie.radios;
        UUID speaker = sender.getPlayer().getUuid();
        Radio.State from = radios.get(speaker);
        if (from == null || from.held() == 0) return;
        VoicechatServerApi api = event.getVoicechat();
        // A channel of its own: the same voice may also be arriving as ordinary proximity chat.
        UUID air = UUID.nameUUIDFromBytes(("walkie_talkie:" + speaker).getBytes(StandardCharsets.UTF_8));
        radios.forEach((listener, to) -> {
            if (listener.equals(speaker) || !Radio.overTheAir(from, to)) return;
            VoicechatConnection connection = api.getConnectionOf(listener);
            if (connection == null) return;
            api.sendStaticSoundPacketTo(connection,
                event.getPacket().staticSoundPacketBuilder().channelId(air).build());
        });
    }
}
