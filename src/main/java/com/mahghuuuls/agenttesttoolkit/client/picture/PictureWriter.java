package com.mahghuuuls.agenttesttoolkit.client.picture;

import net.minecraft.client.Minecraft;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The one thread for work on pictures that must not hold up the game. Jobs run one after another
 * in the order they were given. The thread starts with the first job and never keeps the game from
 * closing.
 */
final class PictureWriter {

    /** A job: the first part on the picture thread, the second on the game's own thread after it. */
    interface Job {
        void work() throws Exception;

        /** @param failed what stopped {@link #work}; null when it ended well */
        void done(Throwable failed);
    }

    /** The most memory the pictures waiting for the thread may take, the one it works on included. */
    static final long MAX_HELD_BYTES = 256L << 20;

    private ExecutorService thread;
    private long held;

    /** Sets memory aside for a picture's pixels; false when that is more than may be held. */
    boolean hold(long bytes) {
        if (held + bytes > MAX_HELD_BYTES) {
            return false;
        }
        held += bytes;
        return true;
    }

    void release(long bytes) {
        held -= bytes;
    }

    /** Client thread only. A job the thread cannot take is told so at once, so its caller always hears of it. */
    void submit(Job job) {
        if (thread == null) {
            thread = Executors.newSingleThreadExecutor(work -> {
                Thread made = new Thread(work, "Agent Test Toolkit pictures");
                made.setDaemon(true);
                return made;
            });
        }
        Runnable work = () -> {
            Throwable failed = null;
            try {
                job.work();
            } catch (Throwable stopped) {
                // Whatever it is, someone waits for an answer and no one else catches it on this thread.
                failed = stopped;
            }
            Throwable result = failed;
            Minecraft.getMinecraft().addScheduledTask(() -> job.done(result));
        };
        try {
            thread.execute(work);
        } catch (RuntimeException | OutOfMemoryError refused) {
            // The system had no room for one more thread; the game goes on without it.
            job.done(refused);
        }
    }
}
