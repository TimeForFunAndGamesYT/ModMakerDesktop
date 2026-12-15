package com.modmaker.modmaker;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import ws.schild.jave.Encoder;
import ws.schild.jave.MultimediaObject;
import ws.schild.jave.encode.AudioAttributes;
import ws.schild.jave.encode.EncodingAttributes;

/** Minecraft requires Ogg Vorbis; original audio is never changed. */
final class AudioImport {
    static byte[] convert(Path source) throws IOException {
        if (!Files.isRegularFile(source) || Files.size(source) > 20L * 1024 * 1024) throw new IOException("Choose an audio file up to 20 MB.");
        Path output = Files.createTempFile("modmaker-audio-", ".ogg");
        try {
            MultimediaObject input = new MultimediaObject(source.toFile());
            long duration = input.getInfo().getDuration();
            if (duration <= 0 || duration > 60_000) throw new IOException("Use an audio clip up to 60 seconds long.");
            AudioAttributes audio = new AudioAttributes();
            audio.setCodec("libvorbis"); audio.setChannels(1); audio.setSamplingRate(44100); audio.setBitRate(96000);
            EncodingAttributes attributes = new EncodingAttributes(); attributes.setOutputFormat("ogg"); attributes.setAudioAttributes(audio);
            new Encoder().encode(input, output.toFile(), attributes);
            byte[] result = Files.readAllBytes(output);
            if (result.length < 4 || result[0] != 'O' || result[1] != 'g' || result[2] != 'g' || result[3] != 'S') throw new IOException("Could not convert this audio to Ogg Vorbis.");
            return result;
        } catch (IOException ex) { throw ex; }
        catch (Exception ex) { throw new IOException("Could not read or convert this audio: " + ex.getMessage(), ex); }
        finally { Files.deleteIfExists(output); }
    }
}
