package io.github.thebusybiscuit.slimefun5.core.checks.scenarios;

import java.util.LinkedHashMap;
import java.util.Map;

import javax.annotation.Nonnull;

import io.github.thebusybiscuit.slimefun5.core.checks.CheckContext;

/** The {@code recipe-craft} findings, grouped per machine or type: the first few of a group, then how many more. */
final class CraftFindings {

    private static final int REPORTS_PER_GROUP = 5;

    private final CheckContext context;
    private final Map<String, Integer> problemsPerGroup = new LinkedHashMap<>();
    private int problems;

    CraftFindings(@Nonnull CheckContext context) {
        this.context = context;
    }

    void report(@Nonnull String group, @Nonnull String subject, @Nonnull String problem) {
        problems++;
        if (problemsPerGroup.merge(group, 1, Integer::sum) <= REPORTS_PER_GROUP) {
            context.findings().report(RecipeCraftCheck.NAME, subject, problem);
        }
    }

    /** Names the step being run, so whatever it logs or throws can be traced to it. */
    void describe(@Nonnull String what) {
        context.describe(RecipeCraftCheck.NAME + " " + what);
    }

    /** Reports, for each group past the limit, how many problems were not reported one by one. */
    void finish() {
        for (Map.Entry<String, Integer> group : problemsPerGroup.entrySet()) {
            if (group.getValue() > REPORTS_PER_GROUP) {
                context.findings().report(RecipeCraftCheck.NAME, group.getKey(), (group.getValue() - REPORTS_PER_GROUP) + " more recipe(s) with problems like the ones above");
            }
        }
    }

    int problems() {
        return problems;
    }
}
