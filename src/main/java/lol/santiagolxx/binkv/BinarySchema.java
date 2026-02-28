package lol.santiagolxx.binkv;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.locks.ReadWriteLock;
import java.util.concurrent.locks.ReentrantReadWriteLock;

/**
 * Base clase para definir un esquema
 *
 * <p>Haz un extend a esta clase y configurá tus campos con {@code public final Field<T>}.
 * Cada campo conoce su key, tipo y valor default
 *
 * <h2>Single instance (singleton)</h2>
 * <pre>{@code
 * public class Settings extends BinarySchema {
 *     public static final Settings INSTANCE = BinarySchema.openSingleton(
 *         Settings.class, Path.of("settings.bin"), 534e5458
 *     );
 *
 *     public final Field<String>   theme         = field("theme",          "dark");
 *     public final Field<Integer>  maxMemory     = field("max_memory",     4096);
 *     public final Field<Boolean>  closeOnLaunch = field("close_on_launch", false);
 *     public final Field<String[]> recent        = fieldArray("recent");
 * }
 *
 * // Uso
 * Settings.INSTANCE.theme.set("light");
 * String theme = Settings.INSTANCE.theme.get();
 * Settings.INSTANCE.save();
 * }</pre>
 *
 * <h2>Multiples instancias</h2>
 * <pre>{@code
 * public class InstanceConfig extends BinarySchema {
 *     public final Field<String>  loader    = field("loader",     "vanilla");
 *     public final Field<String>  mcVersion = field("mc_version", "1.20.1");
 *     public final Field<Integer> java      = field("java",       21);
 * }
 *
 * // Nótese que aca se pone path
 * InstanceConfig cfg = BinarySchema.open(InstanceConfig.class, path, MAGIC);
 * cfg.loader.set("fabric");
 * cfg.save();
 * }</pre>
 */
public abstract class BinarySchema {

    private final BinaryStore   store;
    private final ReadWriteLock lock;

    // -------------------------------------------------------------------------
    // Métodos de factory
    // -------------------------------------------------------------------------

    /**
     * Crea o abre una instancia de esquema
     *
     * @param schemaClass El esquema a instanciar
     * @param path        path al archivo binario
     * @param magic       identificador de 4 bytes (e.g. {@code 0x534e5458})
     */
    public static <T extends BinarySchema> T open(Class<T> schemaClass, Path path, int magic) throws IOException {
        BinaryStore store = BinaryStore.open(path, magic);
        return instantiate(schemaClass, store);
    }

    /**
     * Abre o crea una instancia singleton
     * La instancia se construye al cargar la clase. Llámalo desde un inicializador estático
     *
     * <pre>{@code
     * public static final Settings INSTANCE = BinarySchema.openSingleton(
     *     Settings.class, Path.of("settings.bin"), 0x534e5458
     * );
     * }</pre>
     */
    public static <T extends BinarySchema> T openSingleton(Class<T> schemaClass, Path path, int magic) {
        try {
            return open(schemaClass, path, magic);
        } catch (IOException e) {
            throw new RuntimeException("Failed to open singleton schema at: " + path, e);
        }
    }

    // -------------------------------------------------------------------------
    // Persistencia
    // -------------------------------------------------------------------------

    /**
     * Guarda al disco con escritura atómica.
     * Thread-safe.
     */
    public final void save() throws IOException {
        lock.writeLock().lock();
        try {
            store.save();
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * Chequea si el dirty esta en true y guarda
     */
    public final void saveIfDirty() throws IOException {
        if (store.isDirty()) save();
    }

    /**
     *  Recarga con los datos del disco borrando cambios sin guardar
     * Thread-safe.
     */
    public final void reload() throws IOException {
        lock.writeLock().lock();
        try {
            store.reload();
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * Wipea el store dejando con los valores default
     * Se requiere hacer save() para guardar los cambios
     */
    public final void clear() {
        lock.writeLock().lock();
        try {
            store.clearRaw();
        } finally {
            lock.writeLock().unlock();
        }
    }

    public final boolean isDirty() { return store.isDirty(); }
    public final Path    path()    { return store.path();    }

    // -------------------------------------------------------------------------
    // factories de fields
    // -------------------------------------------------------------------------

    /**
     * Declara un campo tipado {@code public final Field<T>}.
     */
    @SuppressWarnings("unchecked")
    protected final <T> Field<T> field(String key, T defaultValue) {
        if (defaultValue == null)
            throw new IllegalArgumentException("Default value cannot be null for field: " + key);
        return new Field<>(key, defaultValue, (Class<T>) defaultValue.getClass(), store, lock);
    }

    /**
     * Declara un campo String[].
     */
    protected final Field<String[]> fieldArray(String key, String... defaultValue) {
        return new Field<>(key, defaultValue, String[].class, store, lock);
    }

    // -------------------------------------------------------------------------
    // Inicialización interna
    // -------------------------------------------------------------------------

    /**
     * Inyecta el store y el lock antes que el constructor de la subclase corra sus campos
     * Usa un thread-local para pasar el store, ya que Java no permite la inyección antes de que se ejecute el constructor.
     */
    private static final ThreadLocal<BinaryStore> INIT_STORE = new ThreadLocal<>();

    private static <T extends BinarySchema> T instantiate(Class<T> schemaClass, BinaryStore store) {
        INIT_STORE.set(store);
        try {
            return schemaClass.getDeclaredConstructor().newInstance();
        } catch (Exception e) {
            throw new RuntimeException("Failed to instantiate schema " + schemaClass.getName() +
                    ". Make sure it has a public no-arg constructor.", e);
        } finally {
            INIT_STORE.remove();
        }
    }

    /**
     * Se llama implícitamente cuando se construye la subclase.
     * Toma el store inyectado vía ThreadLocal.
     */
    protected BinarySchema() {
        BinaryStore injected = INIT_STORE.get();
        if (injected == null)
            throw new IllegalStateException(
                    "BinarySchema must be instantiated via BinarySchema.open() or BinarySchema.openSingleton()");
        this.store = injected;
        this.lock  = new ReentrantReadWriteLock();
    }
}