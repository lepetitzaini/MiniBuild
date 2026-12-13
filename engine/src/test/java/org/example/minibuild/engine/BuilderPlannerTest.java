package org.example.minibuild.engine;

import org.example.minibuild.core.TaskId;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

public class BuilderPlannerTest {
    @Test
    void packageRequiresTestInTheSameModule(){
        TaskId packageTask = new TaskId("app","package");
        TaskId testTask = new TaskId("app","test");
        BuilderPlanner planner = new BuilderPlanner();
        var prerequisites = planner.directPrerequisites(packageTask);

        assertTrue(prerequisites.contains(testTask));
    }
    @Test
    void testRequiresCompileInTheSameModule(){
        BuilderPlanner planner = new BuilderPlanner();
        TaskId requested = new TaskId("report","test");
        TaskId expected = new TaskId("report","compile");

        assertTrue(planner.directPrerequisites(requested).contains(expected));
    }
}
