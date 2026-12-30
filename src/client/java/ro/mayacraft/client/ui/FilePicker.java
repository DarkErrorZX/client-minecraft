package ro.mayacraft.client.ui;

import java.nio.file.Path;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import org.lwjgl.sdl.SDLDialog;
import org.lwjgl.sdl.SDL_DialogFileCallback;
import org.lwjgl.sdl.SDL_DialogFileFilter;
import org.lwjgl.system.MemoryUtil;

/** Fereastra sistemului pentru ales un fisier PNG. */
final class FilePicker {
    // Sistemul le foloseste cat timp fereastra este deschisa, deci nu se elibereaza niciodata.
    private static SDL_DialogFileFilter.Buffer png;
    private static SDL_DialogFileCallback back;
    private static Consumer<Path> done;
    private static Runnable failed;

    private FilePicker() {}

    /** missing se cheama daca sistemul nu are o astfel de fereastra; la renuntare nu se cheama nimic. */
    static void png(Consumer<Path> chosen, Runnable missing) {
        done = chosen;
        failed = missing;
        try {
            if (back == null) {
                png = SDL_DialogFileFilter.calloc(1);
                png.get(0).set(MemoryUtil.memUTF8("PNG"), MemoryUtil.memUTF8("png"));
                back = SDL_DialogFileCallback.create((user, files, filter) -> {
                    // Poate veni de pe alt fir, iar memoria este valabila doar aici.
                    long first = files == 0 ? 0 : MemoryUtil.memGetAddress(files);
                    String path = first == 0 ? null : MemoryUtil.memUTF8(first);
                    if (files == 0) Minecraft.getInstance().execute(failed);
                    else if (path != null) Minecraft.getInstance().execute(() -> done.accept(Path.of(path)));
                });
            }
            SDLDialog.SDL_ShowOpenFileDialog(back, 0, Minecraft.getInstance().getWindow().handle(), png, (CharSequence) null, false);
        } catch (LinkageError | RuntimeException e) {
            missing.run();
        }
    }
}
