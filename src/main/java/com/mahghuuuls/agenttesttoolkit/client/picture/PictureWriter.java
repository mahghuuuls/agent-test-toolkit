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
        void work();

        /** @param failed what stopped {@link #work}; null when it ended well */
        void done(Throwable failed);
    }

    private ExecutorService thread;

    void submit(Job job) {
        if (thread == null) {
            thread = Executors.newSingleThreadExecutor(work -> {
                Thread made = new Thread(work, "Agent Test Toolkit pictures");
                made.setDaemon(true);
                return made;
            });
        }
        thread.execute(() -> {
            Throwable failed = null;
            try {
                job.work();
            } catch (Throwable stopped) {
                // Whatever it is, someone waits for an answer and no one else catches it on this thread.
                failed = stopped;
            }
            Throwable result = failed;
            Minecraft.getMinecraft().addScheduledTask(() -> job.done(result));
        });
    }
}
