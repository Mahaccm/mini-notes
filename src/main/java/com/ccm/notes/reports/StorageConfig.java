package com.ccm.notes.reports;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

// The storage bean exists only when GCS_BUCKET is set. Without it the app starts normally and
// the report endpoints answer 503 (see ReportService).
@Configuration
class StorageConfig {

    @Bean
    @ConditionalOnExpression("!'${app.reports.bucket:}'.isBlank()")
    ReportStorage reportStorage(@Value("${app.reports.bucket}") String bucket) {
        return new GcsReportStorage(bucket.trim());
    }
}
