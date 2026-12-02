package berryboy.phone;

import berryboy.phone.library.FileUrls;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import javax.microedition.io.Connector;
import javax.microedition.io.file.FileConnection;

/** Bounded JSR-75 IO. The caller owns file permissions and the target generation. */
final class PhoneFiles {
    private PhoneFiles() { }
    static byte[] readBios(String url) throws IOException {
        if (url == null || url.length() == 0) throw new IOException("Select a GBA BIOS in Display & audio > BIOS file");
        byte[] bytes = read(url, 16384);
        if (bytes.length != 16384) throw new IOException("GBA BIOS must be exactly 16 KiB (16384 bytes)");
        return bytes;
    }
    static String childUrl(String directory, String name) throws IOException {
        return FileUrls.child(directory, name);
    }
    static byte[] readSave(String url, int size) throws IOException {
        if (url == null || !FileUrls.matches(url, ".sav")) throw new IOException("Choose a .sav file");
        byte[] data = read(url, size);
        if (data.length != size) throw new IOException("Battery save must be " + size + " bytes for this game");
        return data;
    }
    static byte[] read(String url, int maximum) throws IOException {
        checkUrl(url);
        FileConnection file = (FileConnection) Connector.open(url, Connector.READ);
        try {
            if (!file.exists() || file.isDirectory()) throw new IOException("File not found: " + url);
            long size = file.fileSize();
            if (size < 0 || size > maximum) throw new IOException("File exceeds supported size");
            byte[] data = new byte[(int) size];
            InputStream input = file.openInputStream();
            try {
                int position = 0;
                while (position < data.length) {
                    int count = input.read(data, position, data.length - position);
                    if (count <= 0) throw new IOException("Incomplete file read");
                    position += count;
                }
            } finally { input.close(); }
            return data;
        } finally { file.close(); }
    }
    static void writeGeneration(String url, byte[] data) throws IOException {
        checkUrl(url);
        FileConnection file = (FileConnection) Connector.open(url, Connector.READ_WRITE);
        try {
            if (!file.exists()) file.create();
            file.truncate(0);
            write(file, data);
        } finally { file.close(); }
    }
    static void exportSave(String directory, String name, byte[] data) throws IOException {
        String folder = FileUrls.directory(directory);
        if (folder.equals(FileUrls.ROOTS)) throw new IOException("Choose a destination folder");
        validateSaveName(name);
        FileConnection target = (FileConnection) Connector.open(FileUrls.child(folder, name), Connector.READ);
        try {
            if (target.exists()) throw new IOException("A file with that name already exists");
        } finally { target.close(); }

        String stagingUrl = FileUrls.child(folder, name + ".berryboy-tmp");
        boolean created = false;
        try {
            FileConnection staged = (FileConnection) Connector.open(stagingUrl, Connector.READ_WRITE);
            try {
                staged.create();
                created = true;
                write(staged, data);
            } finally { staged.close(); }

            staged = (FileConnection) Connector.open(stagingUrl, Connector.READ_WRITE);
            try {
                staged.rename(name); // JSR-75 rejects an existing destination, including a late arrival.
                created = false;
            } finally {
                try { staged.close(); }
                catch (IOException error) { if (created) throw error; } // Rename has already published the complete save.
            }
        } finally {
            if (created) deleteIncompleteExport(stagingUrl);
        }
    }
    private static void write(FileConnection file, byte[] data) throws IOException {
        OutputStream output = file.openOutputStream();
        try { output.write(data); output.flush(); } finally { output.close(); }
    }
    private static void validateSaveName(String name) throws IOException {
        if (name.length() <= 4 || name.length() > 64 || name.charAt(0) == '.' || !FileUrls.matches(name, ".sav"))
            throw new IOException("Enter a file name ending in .sav");
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (c < 32 || c == '/' || c == 92 || c == ':' || c == 127) throw new IOException("Use a file name without a path");
        }
    }
    private static void deleteIncompleteExport(String url) {
        try {
            FileConnection file = (FileConnection) Connector.open(url, Connector.READ_WRITE);
            try { if (file.exists()) file.delete(); } finally { file.close(); }
        } catch (Exception ignored) {
            // Keep the original write error. Any leftover file has the staging suffix.
        }
    }
    private static void checkUrl(String url) {
        if (url == null || !url.startsWith("file:///")) throw new IllegalArgumentException("Use a file:/// URL or Browse");
    }
}
