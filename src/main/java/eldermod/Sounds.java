package eldermod;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.fml.loading.FMLPaths;

import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;
import javax.sound.sampled.FloatControl;
import javax.sound.sampled.LineEvent;
import java.nio.file.Files;
import java.nio.file.Path;

/** The ping before an Elder Mine opens. Each mine can have its own sound. */
final class Sounds {
    static final String[] NAMES = {"Ping", "Pling", "Bell", "Chime", "Big Bell", "Crystal", "Level Up", "Anvil", "My ID", "My File"};
    private static final String[] IDS = {
        "entity.experience_orb.pickup", "block.note_block.pling", "block.note_block.bell", "block.note_block.chime",
        "block.bell.use", "block.amethyst_block.chime", "entity.player.levelup", "block.anvil.land"
    };

    /** What a mine's button shows. */
    static String label(Settings s, String mine) {
        if (!s.on("alert." + mine)) return "Muted";
        int i = s.number("sound." + mine, -1);
        return i < 0 || i >= NAMES.length ? "Default" : NAMES[i];
    }

    /** Default, then every sound, then muted. */
    static void next(Settings s, String mine) {
        int i = s.number("sound." + mine, -1) + 1;
        if (!s.on("alert." + mine)) {
            s.set("alert." + mine, true);
            i = -1;
        } else if (i >= NAMES.length) {
            s.set("alert." + mine, false);
            return;
        }
        s.set("sound." + mine, i);
        ping(s, mine);
    }

    static void ping(Settings s, String mine) {
        int i = s.number("sound." + mine, -1);
        if (i < 0 || i >= NAMES.length) i = Theme.pick(s, "sound.default", 0, NAMES.length);
        float volume = s.number("sound.volume", 100) / 100f;
        if (NAMES[i].equals("My File")) {
            playFile(volume);
            return;
        }
        String id = i < IDS.length ? IDS[i] : s.get("sound.id", IDS[0]);
        try {
            SoundEvent event = SoundEvent.createVariableRangeEvent(Identifier.parse(id));
            Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(Holder.direct(event), 1f, volume));
        } catch (RuntimeException e) {
            ElderHelper.say("That sound ID does not work: " + id);
        }
    }

    private static void playFile(float volume) {
        Path file = FMLPaths.CONFIGDIR.get().resolve("minebounds-ping.wav");
        if (!Files.exists(file)) {
            ElderHelper.say("Put a WAV file named minebounds-ping.wav in your config folder");
            return;
        }
        try (var in = AudioSystem.getAudioInputStream(file.toFile())) {
            Clip clip = AudioSystem.getClip();
            clip.open(in);
            if (clip.isControlSupported(FloatControl.Type.MASTER_GAIN)) {
                FloatControl gain = (FloatControl) clip.getControl(FloatControl.Type.MASTER_GAIN);
                gain.setValue(Math.max(gain.getMinimum(), (float) (20 * Math.log10(Math.max(0.01f, volume)))));
            }
            clip.addLineListener(event -> {
                if (event.getType() == LineEvent.Type.STOP) clip.close();
            });
            clip.start();
        } catch (Exception e) {
            ElderHelper.say("Could not play minebounds-ping.wav. Use a normal 16-bit WAV file");
        }
    }
}
