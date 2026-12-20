package com.saas.permissions.project.api.project;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

/**
 * The {@code app.project-import.*} properties.
 *
 * @param maxSize the largest body {@code POST /projects/import} accepts; a project exported by the panel is a few KB
 */
@ConfigurationProperties("app.project-import")
public record ProjectImportProperties(@DefaultValue("1MB") DataSize maxSize) {
}
