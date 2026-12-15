package org.airahub.interophub.config;

import jakarta.servlet.ServletContextEvent;
import jakarta.servlet.ServletContextListener;
import jakarta.servlet.annotation.WebListener;
import java.util.concurrent.ScheduledExecutorService;
import java.util.logging.Logger;
import org.airahub.interophub.service.SmallGroupCampaignScheduler;

/** Starts and stops the Small Group invitation campaign sender. */
@WebListener
public class SmallGroupCampaignSchedulerListener implements ServletContextListener {

    private static final Logger LOGGER = Logger.getLogger(SmallGroupCampaignSchedulerListener.class.getName());

    @Override
    public void contextInitialized(ServletContextEvent sce) {
        SmallGroupCampaignScheduler.start();
        LOGGER.info("Small Group campaign scheduler started.");
    }

    @Override
    public void contextDestroyed(ServletContextEvent sce) {
        ScheduledExecutorService running = SmallGroupCampaignScheduler.stop();
        if (running != null) {
            ExecutorShutdown.stop(running, "Small Group campaign scheduler", LOGGER);
            LOGGER.info("Small Group campaign scheduler stopped.");
        }
    }
}
