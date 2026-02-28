package lol.santiagolxx.binkv;

import java.util.concurrent.locks.ReadWriteLock;

/**
 * Un campo tipado que pertenece a {@link BinarySchema}.
 * Mantiene el nombre de la key, el valor default y una referencia al mapa del store y al lock
 *
 * <p>NO instanciar directamente, mejor usa {@link BinarySchema#field} o {@link BinarySchema#fieldArray}.
 */
public final class Field<T> {

    private final String        key;
    private final T             defaultValue;
    private final Class<T>      type;
    private final BinaryStore   store;
    private final ReadWriteLock lock;

    Field(String key, T defaultValue, Class<T> type, BinaryStore store, ReadWriteLock lock) {
        this.key          = key;
        this.defaultValue = defaultValue;
        this.type         = type;
        this.store        = store;
        this.lock         = lock;
    }

    // -------------------------------------------------------------------------
    // lectura xd
    // -------------------------------------------------------------------------

    /**
     * Devuelve el valor guardado o el default si no está seteado
     * Thread-safe (read lock).
     */
    @SuppressWarnings("unchecked")
    public T get() {
        lock.readLock().lock();
        try {
            Object v = store.getRaw(key);
            if (type.isInstance(v)) return (T) v;
            return defaultValue;
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Retorna true si hay un valor que no sea default
     */
    public boolean isSet() {
        lock.readLock().lock();
        try {
            return store.getRaw(key) != null;
        } finally {
            lock.readLock().unlock();
        }
    }

    /**
     * Retorna el valor default configurado
     */
    public T getDefault() {
        return defaultValue;
    }

    // -------------------------------------------------------------------------
    // Escritura
    // -------------------------------------------------------------------------

    /**
     * Setea el valor y marca el store como dirty
     * Thread-safe (write lock).
     */
    public void set(T value) {
        if (value == null) throw new IllegalArgumentException("Value cannot be null for field: " + key);
        lock.writeLock().lock();
        try {
            store.putRaw(key, value);
        } finally {
            lock.writeLock().unlock();
        }
    }

    /**
     * Remueve el valor guardado, el siguiente get() retornará el valor default
     */
    public void unset() {
        lock.writeLock().lock();
        try {
            store.removeRaw(key);
        } finally {
            lock.writeLock().unlock();
        }
    }

    public String key() { return key; }

    @Override
    public String toString() {
        return "Field[" + key + "=" + get() + "]";
    }
}