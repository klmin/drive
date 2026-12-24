package com.stowbase.content.insight;

import com.stowbase.content.docai.label.DocumentLabelLookup;
import com.stowbase.content.malware.status.MalwareStatusLookup;
import com.stowbase.content.pii.query.PiiStatusLookup;
import com.stowbase.drive.partition.PartitionKey;
import com.stowbase.drive.resource.insight.DocumentLabels;
import com.stowbase.drive.resource.insight.MalwareScanStatus;
import com.stowbase.drive.resource.insight.PiiFinding;
import com.stowbase.drive.resource.insight.PiiLevel;
import com.stowbase.drive.resource.insight.ResourceInsights;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
class DefaultResourceInsights implements ResourceInsights {

    private final MalwareStatusLookup malwareStatusLookup;
    private final PiiStatusLookup piiStatusLookup;
    private final DocumentLabelLookup documentLabelLookup;

    @Override
    public Map<PartitionKey, MalwareScanStatus> malwareStatuses(Collection<PartitionKey> files) {
        return malwareStatusLookup.currentStatuses(files);
    }

    @Override
    public Map<PartitionKey, PiiLevel> piiLevels(Collection<PartitionKey> files) {
        return piiStatusLookup.currentLevels(files);
    }

    @Override
    public Optional<PiiFinding> piiFinding(PartitionKey file) {
        return piiStatusLookup.current(file);
    }

    @Override
    public Optional<DocumentLabels> labels(PartitionKey file) {
        return documentLabelLookup.current(file);
    }
}
