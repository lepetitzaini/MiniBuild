package org.example.minibuild.bootstrap;

import org.example.minibuild.core.BuildService;
import org.example.minibuild.engine.BuilderPlanner;
import org.example.minibuild.engine.DefaultBuildService;
import org.example.minibuild.engine.FileBuildCache;
import org.example.minibuild.engine.JavaTasks;
import org.example.minibuild.engine.TaskExecutor;
import org.example.minibuild.resolver.JsonDescriptorReader;
import org.example.minibuild.resolver.LocalDependencyResolver;

/** Shared composition root for the CLI and JavaFX application. */
public final class BuildServices {
    private BuildServices() {}

    public static BuildService create() {
        return new DefaultBuildService(
                new JsonDescriptorReader(), new LocalDependencyResolver(),
                new BuilderPlanner(), new TaskExecutor(),
                FileBuildCache::new, new JavaTasks());
    }
}
