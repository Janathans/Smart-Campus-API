package com.westminster.smartcampus;

import javax.ws.rs.ApplicationPath;
import javax.ws.rs.core.Application;

/**
 * JAX-RS Application entry point.
 *
 * The @ApplicationPath annotation registers this WAR's REST API under /api/v1.
 * When deployed to Tomcat or GlassFish, the servlet container discovers this
 * class automatically via the Jakarta EE servlet initialiser - no web.xml or
 * Main class is required.
 *
 * All @Path resource classes and @Provider classes (mappers, filters) on the
 * classpath are auto-discovered by Jersey's servlet integration.
 */
@ApplicationPath("/api/v1")
public class SmartCampusApplication extends Application {
    // No manual registration needed - Jersey scans the classpath automatically.
}
