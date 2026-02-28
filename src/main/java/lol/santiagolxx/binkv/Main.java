package lol.santiagolxx.binkv;
import java.nio.file.Path;

class Settings extends BinarySchema {
    public static final Settings INSTANCE = BinarySchema.openSingleton(
            Settings.class,
            Path.of("/tmp/cubic/Test.cub"),
            0x534e5348
    );

    public final Field<String> theme = field("theme", "dark");
    public final Field<Integer> maxMemory = field("maxMemory", 4096);
}

class Main {
    public static void main(String[] args) throws Exception {
        int xd = Settings.INSTANCE.maxMemory.get();
        System.out.println(xd);
        Settings.INSTANCE.maxMemory.set(8192);
        Settings.INSTANCE.saveIfDirty();
        xd = Settings.INSTANCE.maxMemory.get();
        System.out.println(xd);
    }
}