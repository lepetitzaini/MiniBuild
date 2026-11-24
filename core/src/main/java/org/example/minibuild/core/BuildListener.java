package org.example.minibuild.core;

/** Receives events in order for each task. Different workers may call concurrently. */
@FunctionalInterface
public interface BuildListener {
    void onEvent(BuildEvent event);
}
