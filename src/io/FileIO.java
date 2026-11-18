package io;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public class FileIO {
    public FileIO() {}

    public static String readFile(String filename) throws IOException {
        return Files.readString(Path.of(filename), StandardCharsets.UTF_8);
    }

    public static void writeFileByLine(String filename, Iterable<?> contents) throws IOException {
        try (BufferedWriter writer = Files.newBufferedWriter(Path.of(filename), StandardCharsets.UTF_8)) {
            for (Object content : contents) {
                writer.write(content.toString());
                writer.newLine();
            }
        }
    }

    public static void writeFile(String filename, String content) throws IOException {
        Files.writeString(Path.of(filename), content, StandardCharsets.UTF_8);
    }
}
