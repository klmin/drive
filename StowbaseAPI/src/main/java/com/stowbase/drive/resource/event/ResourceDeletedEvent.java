package com.stowbase.drive.resource.event;

import java.util.List;

public record ResourceDeletedEvent(List<String> deleteKeys) {}
