package org.airahub.interophub.service;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Sends Small Group invitation campaigns, and InteropHub-managed calendar invites
 * ({@link MeetingInviteService}), on one background thread: every minute,
 * and straight away when staff send or add people ({@link #kick()}). One thread,
 * so no invitation is sent twice.
 */
public final class SmallGroupCampaignScheduler {

    private static final Logger LOGGER = Logger.getLogger(SmallGroupCampaignScheduler.class.getName());
    static final int POLL_INTERVAL_SECONDS = 60;

    private static volatile ScheduledExecutorService scheduler;

    private SmallGroupCampaignScheduler() {
    }

    public static synchronized ScheduledExecutorService start() {
        if (scheduler == null) {
            scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "small-group-campaign-scheduler");
                t.setDaemon(true);
                return t;
            });
            scheduler.scheduleWithFixedDelay(SmallGroupCampaignScheduler::run, POLL_INTERVAL_SECONDS,
                    POLL_INTERVAL_SECONDS, TimeUnit.SECONDS);
        }
        return scheduler;
    }

    /** Stops the scheduler; returns it so the caller can wait for it, or null if it never started. */
    public static synchronized ScheduledExecutorService stop() {
        ScheduledExecutorService running = scheduler;
        scheduler = null;
        return running;
    }

    /** Sends what's due now, on the scheduler's thread. Does nothing when the scheduler isn't running (tests). */
    public static void kick() {
        ScheduledExecutorService running = scheduler;
        if (running != null) {
            try {
                running.execute(SmallGroupCampaignScheduler::run);
            } catch (RuntimeException ex) {
                LOGGER.log(Level.WARNING, "Could not start sending Small Group invitations", ex);
            }
        }
    }

    /**
     * Runs a task on the scheduler's thread, so it never overlaps a send. When the
     * scheduler isn't running (tests), runs it here.
     */
    public static void submit(Runnable task) {
        ScheduledExecutorService running = scheduler;
        if (running == null) {
            task.run();
            return;
        }
        running.execute(() -> {
            try {
                task.run();
            } catch (Exception ex) {
                LOGGER.log(Level.SEVERE, "Unexpected error in a Small Group campaign task", ex);
            }
        });
    }

    private static void run() {
        try {
            new SmallGroupCampaignService().processDue();
        } catch (Exception ex) {
            LOGGER.log(Level.SEVERE, "Unexpected error sending Small Group invitations", ex);
        }
        try {
            // InteropHub-managed calendar invites go on this thread too, so none is sent twice.
            new MeetingInviteService().processDue();
        } catch (Exception ex) {
            LOGGER.log(Level.SEVERE, "Unexpected error sending calendar invites", ex);
        }
    }
}
