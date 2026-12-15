package com.modmaker.modmaker;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipFile;
import javax.sound.sampled.*;
import ws.schild.jave.Encoder;
import ws.schild.jave.MultimediaObject;
import ws.schild.jave.encode.AudioAttributes;
import ws.schild.jave.encode.EncodingAttributes;
import static org.junit.jupiter.api.Assertions.*;

class SoundAndTabTest {
    @TempDir Path temp;
    @Test void respectsExternalSoundEditsAndCanReturnToDefaults() throws Exception {
        ModProject p = ModProject.create(temp, "Conflict Check", "");
        var item = p.add("item", "Ruby");
        p.setSounds(item, Map.of("use", "custom"), Map.of("use", new byte[] {1,2,3}));
        p.save();
        Path audio = p.root().resolve("src/main/resources/assets/conflict_check/sounds/modmaker/ruby_use.ogg");
        Files.write(audio, new byte[] {9,9});
        p.setSounds(item, Map.of("use", "custom"), Map.of("use", new byte[] {4,5}));
        assertThrows(java.io.IOException.class, p::save);
        assertArrayEquals(new byte[] {9,9}, Files.readAllBytes(audio));
        Files.write(audio, new byte[] {1,2,3});
        p = ModProject.open(p.root());
        p.setSounds(item, Map.of(), Map.of()); p.save();
        p = ModProject.open(p.root());
        assertTrue(p.sounds(item).isEmpty());
        assertEquals("{}", Files.readString(p.root().resolve("src/main/resources/assets/conflict_check/sounds.json")).trim());
    }
    @Test void audioAndCreativeTabsPersistAndBuild() throws Exception {
        Path wav = temp.resolve("sample.wav"), mp3 = temp.resolve("sample.mp3");
        byte[] samples = new byte[4410 * 2];
        for (int i = 0; i < 4410; i++) { short sample = (short)(Math.sin(i * 2 * Math.PI * 440 / 44100) * 9000); samples[2*i]=(byte)sample; samples[2*i+1]=(byte)(sample>>8); }
        try (var stream = new AudioInputStream(new ByteArrayInputStream(samples), new AudioFormat(44100, 16, 1, true, false), samples.length / 2)) { AudioSystem.write(stream, AudioFileFormat.Type.WAVE, wav.toFile()); }
        AudioAttributes audio = new AudioAttributes(); audio.setCodec("libmp3lame"); audio.setChannels(1); audio.setBitRate(96000); audio.setSamplingRate(44100);
        EncodingAttributes attrs = new EncodingAttributes(); attrs.setOutputFormat("mp3"); attrs.setAudioAttributes(audio);
        new Encoder().encode(new MultimediaObject(wav.toFile()), mp3.toFile(), attrs);
        byte[] ogg = AudioImport.convert(mp3);
        assertEquals("OggS", new String(ogg, 0, 4, java.nio.charset.StandardCharsets.US_ASCII));
        assertThrows(java.io.IOException.class, () -> AudioImport.convert(temp.resolve("missing.mp3")));
        String target = System.getenv("MODMAKER_TEST_DEST");
        Path parent = target == null ? temp : Path.of(target);
        Files.createDirectories(parent);
        ModProject p = ModProject.create(parent, "Sound Tab Check", "");
        var item = p.add("item", "Ruby"); var block = p.add("block", "Ruby Block"); var tab = p.add("tab", "Ruby Gear");
        p.setSounds(item, Map.of("use", "custom"), Map.of("use", ogg));
        p.setSounds(block, Map.of("break", "custom", "step", "minecraft:block.wood.step"), Map.of("break", ogg));
        p.setCreativeTab(tab, item.id(), List.of(item.id(), block.id()));
        p.save(); assertFalse(p.isDirty());
        p = ModProject.open(p.root());
        assertEquals("custom", p.sounds(item).get("use"));
        assertEquals("minecraft:block.wood.step", p.sounds(block).get("step"));
        assertEquals(List.of("ruby", "ruby_block"), p.creativeTab(tab).contents());
        assertEquals("ruby", p.creativeTab(tab).icon());
        assertArrayEquals(ogg, Files.readAllBytes(p.root().resolve("src/main/resources/assets/sound_tab_check/sounds/modmaker/ruby_use.ogg")));
        p.rename(tab, "Gem Gear"); p.save(); p = ModProject.open(p.root());
        assertEquals("Gem Gear", p.entries().get(2).name());
        assertEquals("ruby_gear", p.entries().get(2).id());
        Path jar = FabricBuilder.build(p.root());
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            assertNotNull(zip.getEntry("assets/sound_tab_check/sounds.json"));
            assertNotNull(zip.getEntry("assets/sound_tab_check/sounds/modmaker/ruby_use.ogg"));
            assertNotNull(zip.getEntry("assets/sound_tab_check/sounds/modmaker/ruby_block_break.ogg"));
            assertNotNull(zip.getEntry("com/modmaker/generated/m_sound_tab_check/ModContent.class"));
        }
    }
}
