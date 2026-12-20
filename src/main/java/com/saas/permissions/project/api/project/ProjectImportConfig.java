package com.saas.permissions.project.api.project;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import lombok.RequiredArgsConstructor;

/** Puts the size limit in front of the import, and only of the import. */
@Configuration
@EnableConfigurationProperties(ProjectImportProperties.class)
@RequiredArgsConstructor
public class ProjectImportConfig implements WebMvcConfigurer {

    static final String IMPORT_PATH = "/projects/import";

    private final ProjectImportProperties properties;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new ImportSizeLimitInterceptor(properties.maxSize())).addPathPatterns(IMPORT_PATH);
    }
}
