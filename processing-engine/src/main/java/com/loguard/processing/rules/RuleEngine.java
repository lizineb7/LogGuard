package com.loguard.processing.rules;

import com.loguard.common.LogEvent;
import jakarta.ejb.Lock;
import jakarta.ejb.LockType;
import jakarta.ejb.Singleton;

/* Receives every event from the queue consumer (MDB). */
@Singleton
public class RuleEngine {

    @Lock(LockType.WRITE)
    public void process(LogEvent event) {
    }
}