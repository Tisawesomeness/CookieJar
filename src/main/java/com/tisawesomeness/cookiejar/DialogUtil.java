package com.tisawesomeness.cookiejar;

import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;
import org.lwjgl.sdl.SDLDialog;
import org.lwjgl.sdl.SDLError;
import org.lwjgl.sdl.SDL_DialogFileCallback;
import org.lwjgl.sdl.SDL_DialogFileFilter;
import org.lwjgl.system.MemoryStack;

import java.nio.file.Path;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import static org.lwjgl.system.MemoryUtil.*;

public class DialogUtil {
    private DialogUtil() {}

    /**
     * Shows a file open dialog to the user. This function returns immediately and asynchronously passes the
     * result to the consumer, possibly on a different thread. There is no guarantee the chosen path exists.
     * See the <a href="https://wiki.libsdl.org/SDL3/SDL_ShowOpenFileDialog">docs</a>.
     * @param filters list of filters shown in the file dialog, does not prevent users from selecting other kinds of files
     * @param consumer path consumer, will receive null if an error occurred or no file was selected
     */
    public static void showOpenFileDialog(List<Filter> filters, Consumer<@Nullable Path> consumer) {
        showDialog(filters, consumer, (callback, filterBuffer) -> {
            SDLDialog.SDL_ShowOpenFileDialog(
                    callback,
                    NULL, // optional pointer to custom userdata struct (not needed)
                    NULL, // optional pointer to window handle (not needed)
                    filterBuffer,
                    (CharSequence) null, // default file open location
                    false // allow many (false)
            );
        });
    }

    /**
     * Shows a file save dialog to the user. This function returns immediately and asynchronously passes the
     * result to the consumer, possibly on a different thread. There is no guarantee the chosen path does not exist.
     * See the <a href="https://wiki.libsdl.org/SDL3/SDL_ShowSaveFileDialog">docs</a>.
     * @param filters list of filters shown in the file dialog, does not prevent users from selecting other kinds of files
     * @param consumer path consumer, will receive null if an error occurred or no file was selected
     */
    public static void showSaveFileDialog(List<Filter> filters, Consumer<@Nullable Path> consumer) {
        showDialog(filters, consumer, (callback, filterBuffer) -> {
            SDLDialog.SDL_ShowSaveFileDialog(
                    callback,
                    NULL, // optional pointer to custom userdata struct (not needed)
                    NULL, // optional pointer to window handle (not needed)
                    filterBuffer,
                    (CharSequence) null // default file save location
            );
        });
    }

    /**
     * A file dialog filter.
     * @param name Label for the filter
     * @param pattern Semicolon-separated list of file extensions, or "*" for all files
     */
    public record Filter(Component name, String pattern) {}

    private static void showDialog(
            List<Filter> filters, Consumer<@Nullable Path> consumer,
            BiConsumer<SDL_DialogFileCallback, SDL_DialogFileFilter.@Nullable Buffer> biConsumer
    ) {
        Util.nonCriticalIoPool().execute(() -> {
            Holder holder = new Holder();
            holder.callback = SDL_DialogFileCallback.create((_, filelist, _) -> handleCallback(holder, filelist, consumer));

            if (filters.isEmpty()) {
                biConsumer.accept(holder.callback, null);
            } else {
                try (MemoryStack stack = MemoryStack.stackPush()) {
                    SDL_DialogFileFilter.Buffer buffer = SDL_DialogFileFilter.malloc(filters.size(), stack);
                    for (Filter filter : filters) {
                        SDL_DialogFileFilter element = buffer.get();
                        element.name(stack.UTF8(filter.name().getString()));
                        element.pattern(stack.UTF8(filter.pattern()));
                    }
                    buffer.rewind();
                    biConsumer.accept(holder.callback, buffer);
                }
            }
        });
    }

    // Callback in holder is freed when this function returns
    private static void handleCallback(Holder holder, long fileListPointer, Consumer<@Nullable Path> consumer) {
        try {
            consumer.accept(getPath(fileListPointer));
        } finally {
            holder.callback.free();
        }
    }

    // fileListPointer is `char const * const *`:
    // pointer to null-terminated list of pointers to null-terminated UTF-8 file path strings
    // fileListPointer is NULL if an error occurred
    private static @Nullable Path getPath(long fileListPointer) {
        if (fileListPointer == NULL) {
            CookieJar.LOGGER.error("SDL error in file dialog callback: {}", SDLError.SDL_GetError());
            return null;
        }
        // char const *filePointer = *fileListPointer
        long filePointer = memGetAddress(fileListPointer);
        if (filePointer == NULL) {
            return null;
        }
        String fileString = memUTF8(filePointer);
        return Path.of(fileString);
    }

    private static class Holder {
        public SDL_DialogFileCallback callback;
    }

}
