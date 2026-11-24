package org.example.minibuild.core;

/** Frontend entry point for dependency inspection and synchronous build execution. */
public interface BuildService {
    ResolvedProject inspect(ProjectInput input) throws MiniBuildException;

    BuildResult build(BuildRequest request, BuildListener listener)
        throws MiniBuildException;
}
