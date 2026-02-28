package lol.santiagolxx.binkv;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Store interno - maneja el mapa de datos y la serialización
 * El usuario interactúa con {@link BinarySchema}.
 */
final class BinaryStore {

    // Identificador de datos (written to disk)
    static final byte VAL_STRING = 0;
    static final byte VAL_INT    = 1;
    static final byte VAL_LONG   = 2;
    static final byte VAL_BOOL   = 3;
    static final byte VAL_FLOAT  = 4;
    static final byte VAL_ARRAY  = 5;
    static final byte VAL_BYTE   = 6;

    static final byte FORMAT_VERSION = 1;

    private final Path                  path;
    private final int                   magic;
    private final Map<String, Object>   data;
    private final AtomicBoolean         dirty = new AtomicBoolean(false);

    BinaryStore(Path path, int magic, Map<String, Object> data) {
        this.path  = path;
        this.magic = magic;
        this.data  = data;
    }

    // -------------------------------------------------------------------------
    // Acceso crudo (Llamado por el field)
    // -------------------------------------------------------------------------

    Object getRaw(String key) {
        return data.get(key);
    }

    void putRaw(String key, Object value) {
        data.put(key, value);
        dirty.set(true);
    }

    void removeRaw(String key) {
        if (data.remove(key) != null) dirty.set(true);
    }

    void clearRaw() {
        if (!data.isEmpty()) {
            data.clear();
            dirty.set(true);
        }
    }

    Set<String> keysRaw() {
        return Collections.unmodifiableSet(data.keySet());
    }

    // -------------------------------------------------------------------------
    // Persistencia
    // -------------------------------------------------------------------------

    boolean isDirty() { return dirty.get(); }
    Path    path()    { return path; }

    void save() throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        DataOutputStream      out  = new DataOutputStream(baos);

        out.writeInt(magic);
        out.writeByte(FORMAT_VERSION);
        out.writeShort(data.size());

        for (Map.Entry<String, Object> entry : data.entrySet()) {
            writeString(out, entry.getKey());
            writeValue(out, entry.getValue());
        }

        out.flush();

        // Escritor atómico: Escribe primero en un .tmp y luego hace rename
        Path tmp = path.resolveSibling(path.getFileName() + ".tmp");
        Files.createDirectories(path.getParent() != null ? path.getParent() : Path.of("."));
        Files.write(tmp, baos.toByteArray());
        Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);

        dirty.set(false);
    }

    void reload() throws IOException {
        BinaryStore reloaded = load(path, magic);
        data.clear();
        data.putAll(reloaded.data);
        dirty.set(false);
    }

    // -------------------------------------------------------------------------
    // Cargador estático
    // -------------------------------------------------------------------------

    static BinaryStore open(Path path, int magic) throws IOException {
        if (Files.exists(path)) return load(path, magic);
        return new BinaryStore(path, magic, new LinkedHashMap<>());
    }

    private static BinaryStore load(Path path, int magic) throws IOException {
        byte[]          bytes = Files.readAllBytes(path);
        DataInputStream in    = new DataInputStream(new ByteArrayInputStream(bytes));

        int readMagic = in.readInt();
        if (readMagic != magic)
            throw new IOException("Invalid or corrupt file (magic mismatch) at: " + path);

        byte version = in.readByte();
        if (version > FORMAT_VERSION)
            throw new IOException("Unsupported format version " + version + " (max: " + FORMAT_VERSION + ")");

        int entryCount = in.readUnsignedShort();
        Map<String, Object> data = new LinkedHashMap<>(entryCount);

        for (int i = 0; i < entryCount; i++) {
            String key   = readString(in);
            Object value = readValue(in);
            data.put(key, value);
        }

        return new BinaryStore(path, magic, data);
    }

    // -------------------------------------------------------------------------
    // Serialización
    // -------------------------------------------------------------------------

    private static void writeString(DataOutputStream out, String s) throws IOException {
        byte[] bytes = s.getBytes(StandardCharsets.UTF_8);
        out.writeShort(bytes.length);
        out.write(bytes);
    }

    private static void writeValue(DataOutputStream out, Object value) throws IOException {
        switch (value) {
            case String v -> {
                out.writeByte(VAL_STRING);
                writeString(out, v);
            }
            case Integer v -> {
                out.writeByte(VAL_INT);
                out.writeInt(v);
            }
            case Long v -> {
                out.writeByte(VAL_LONG);
                out.writeLong(v);
            }
            case Boolean v -> {
                out.writeByte(VAL_BOOL);
                out.writeByte(v ? 1 : 0);
            }
            case Float v -> {
                out.writeByte(VAL_FLOAT);
                out.writeFloat(v);
            }
            case Byte v -> {
                out.writeByte(VAL_BYTE);
                out.writeByte(v);
            }
            case String[] v -> {
                out.writeByte(VAL_ARRAY);
                out.writeShort(v.length);
                for (String s : v) writeString(out, s);
            }
            default -> throw new IllegalArgumentException("Unsupported type: " + value.getClass().getName());
        }
    }

    private static String readString(DataInputStream in) throws IOException {
        int    len   = in.readUnsignedShort();
        byte[] bytes = new byte[len];
        in.readFully(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private static Object readValue(DataInputStream in) throws IOException {
        byte type = in.readByte();
        return switch (type) {
            case VAL_STRING -> readString(in);
            case VAL_INT    -> in.readInt();
            case VAL_LONG   -> in.readLong();
            case VAL_BOOL   -> in.readByte() == 1;
            case VAL_FLOAT  -> in.readFloat();
            case VAL_BYTE   -> in.readByte();
            case VAL_ARRAY  -> {
                int      count = in.readUnsignedShort();
                String[] arr   = new String[count];
                for (int i = 0; i < count; i++) arr[i] = readString(in);
                yield arr;
            }
            default -> throw new IOException("Unknown value type: " + type);
        };
    }
}