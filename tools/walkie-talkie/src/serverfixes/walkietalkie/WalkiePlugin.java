package serverfixes.walkietalkie;

import de.maxhenkel.voicechat.api.ForgeVoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatConnection;
import de.maxhenkel.voicechat.api.VoicechatPlugin;
import de.maxhenkel.voicechat.api.VoicechatServerApi;
import de.maxhenkel.voicechat.api.events.EntitySoundPacketEvent;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.MicrophonePacketEvent;
import de.maxhenkel.voicechat.api.events.SoundPacketEvent;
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
        registration.registerEvent(EntitySoundPacketEvent.class, WalkiePlugin::muteProximity);
    }

    /** Whoever gets this speaker over the radio must not also hear them from where they stand. */
    private static void muteProximity(EntitySoundPacketEvent event) {
        if (!SoundPacketEvent.SOURCE_PROXIMITY.equals(event.getSource())) return;
        VoicechatConnection sender = event.getSenderConnection();
        VoicechatConnection receiver = event.getReceiverConnection();
        if (sender == null || receiver == null) return;
        var radios = WalkieTalkie.radios;
        Radio.State from = radios.get(sender.getPlayer().getUuid());
        Radio.State to = radios.get(receiver.getPlayer().getUuid());
        if (from != null && to != null && Radio.overTheAir(from, to)) event.cancel();
    }

    private static void transmit(MicrophonePacketEvent event) {
        VoicechatConnection sender = event.getSenderConnection();
        if (sender == null) return;
        var radios = WalkieTalkie.radios;
        UUID speaker = sender.getPlayer().getUuid();
        Radio.State from = radios.get(speaker);
        if (from == null || from.held() == null) return;
        VoicechatServerApi api = event.getVoicechat();
        // A channel of its own, apart from the one this voice uses for ordinary chat.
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
