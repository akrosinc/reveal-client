package org.smartregister.reveal.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.Gson;

import org.jeasy.rules.api.Facts;
import org.jeasy.rules.api.Rules;
import org.jeasy.rules.api.RulesEngine;
import org.jeasy.rules.core.DefaultRulesEngine;
import org.jeasy.rules.core.RulesEngineParameters;
import org.jeasy.rules.mvel.MVELRule;
import org.smartregister.domain.PlanDefinition;
import org.smartregister.reveal.application.RevealApplication;
import org.smartregister.reveal.model.ActivityProgressState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import timber.log.Timber;

/**
 * Evaluates the {@link ActivityProgressState} of a location from the number of its tasks per
 * business status, using the rules in the plan's {@code planConfig.activity_progress_config} (delivered from
 * the plan config template). A plan without a config, or whose rules produce no state, uses the
 * built-in default rules (the original Not Started / In Progress / Complete behaviour).
 *
 * <h3>Config format</h3>
 * <pre>
 * {
 *   "rules": [
 *     {"name": "refused", "priority": 1, "condition": "counts['refused'] != null &amp;&amp; counts['refused'] &gt; 0",
 *      "state": "RED"},
 *     ...
 *   ]
 * }
 * </pre>
 * <ul>
 *   <li>Rules run in ascending {@code priority}; the first rule whose {@code condition} is true
 *   decides the state and the rest are skipped. End with a rule whose condition is {@code true}.</li>
 *   <li>{@code condition} is an MVEL expression over the facts {@code counts} (a map of
 *   {@link #normalise(String) normalised} business status to task count; absent statuses are
 *   {@code null}, so null-check them) and {@code total} (number of tasks).</li>
 *   <li>{@code state} must be the name of an {@link ActivityProgressState}. A rule with a blank
 *   condition or an unknown state is ignored and logged.</li>
 * </ul>
 *
 * <p>Rules are parsed once per plan and cached; call {@link #clearCache()} when plans change.</p>
 */
public final class ActivityProgressEvaluator {

    /** Normalised key for a task with no business status or "Not Visited". */
    public static final String NOT_VISITED = "not visited";
    public static final String IN_PROGRESS = "in progress";

    private static final Gson GSON = new Gson();

    /** One rule as written in the config. */
    static class RuleDefinition {
        String name;
        Integer priority;
        String condition;
        String state;
    }

    /** The config as written in the template. */
    static class Config {
        List<RuleDefinition> rules;
    }

    /** Compiled rules plus the engine that runs them. */
    private static final class CompiledRules {
        private final Rules rules;
        private final RulesEngine engine;

        CompiledRules(Rules rules) {
            this.rules = rules;
            this.engine = new DefaultRulesEngine(new RulesEngineParameters().skipOnFirstAppliedRule(true));
        }

        @Nullable
        ActivityProgressState evaluate(Map<String, Integer> counts, int total) {
            try {
                Facts facts = new Facts();
                Map<String, Object> result = new HashMap<>();
                facts.put("counts", counts);
                facts.put("total", total);
                facts.put("result", result);
                engine.fire(rules, facts);
                Object state = result.get("state");
                return state == null ? null : ActivityProgressState.fromName(state.toString());
            } catch (Exception e) {
                Timber.tag("ActivityProgress").w(e, "Unable to evaluate activity progress rules");
                return null;
            }
        }
    }

    private static final CompiledRules DEFAULT_RULES = compile(defaultDefinitions());

    /** Per plan; a plan without usable config maps to {@link #DEFAULT_RULES}. */
    private static final Map<String, CompiledRules> CACHE = new ConcurrentHashMap<>();

    private ActivityProgressEvaluator() {
    }

    /**
     * Evaluates the state for a location.
     *
     * @param counts task count per {@link #normalise(String) normalised} business status
     * @return the state, or {@code null} when there are no tasks (no row should exist)
     */
    @Nullable
    public static ActivityProgressState evaluate(@Nullable String planId, int total,
                                                 @NonNull Map<String, Integer> counts) {
        if (total <= 0) {
            return null;
        }
        CompiledRules planRules = planId == null ? DEFAULT_RULES : rulesFor(planId);
        ActivityProgressState state = planRules.evaluate(counts, total);
        if (state == null && planRules != DEFAULT_RULES) {
            Timber.tag("ActivityProgress").w("Plan %s rules gave no state; using the default rules", planId);
            state = DEFAULT_RULES.evaluate(counts, total);
        }
        return state;
    }

    /** Forget the parsed rules (call after plans were synced; the next evaluation reloads them). */
    public static void clearCache() {
        CACHE.clear();
    }

    /**
     * Business status in the form used as a key in {@code counts}: trimmed, lower case, underscores
     * as spaces. A blank status is a new task, so it counts as {@link #NOT_VISITED}.
     */
    @NonNull
    public static String normalise(@Nullable String businessStatus) {
        if (businessStatus == null || businessStatus.trim().isEmpty()) {
            return NOT_VISITED;
        }
        return businessStatus.trim().replace('_', ' ').replaceAll("\\s+", " ").toLowerCase();
    }

    // ---------------------------------------------------------------------------------------

    @NonNull
    private static CompiledRules rulesFor(@NonNull String planId) {
        CompiledRules cached = CACHE.get(planId);
        if (cached != null) {
            return cached;
        }
        CompiledRules loaded = load(planId);
        CACHE.put(planId, loaded);
        return loaded;
    }

    @NonNull
    private static CompiledRules load(String planId) {
        try {
            PlanDefinition plan = RevealApplication.getInstance().getPlanDefinitionRepository()
                    .findPlanDefinitionById(planId);
            Object section = plan == null ? null
                    : plan.getPlanConfigSection(PlanDefinition.ACTIVITY_PROGRESS_CONFIG);
            Map<?, ?> raw = section instanceof Map ? (Map<?, ?>) section : null;
            if (raw == null || raw.isEmpty()) {
                return DEFAULT_RULES;
            }
            Config config = GSON.fromJson(GSON.toJsonTree(raw), Config.class);
            CompiledRules compiled = config == null || config.rules == null ? null : compile(config.rules);
            if (compiled == null) {
                Timber.tag("ActivityProgress").w("Plan %s has no usable activity progress rules; using defaults", planId);
                return DEFAULT_RULES;
            }
            return compiled;
        } catch (Exception e) {
            Timber.tag("ActivityProgress").w(e, "Unable to read activity progress config of plan %s; using defaults", planId);
            return DEFAULT_RULES;
        }
    }

    /** Builds the rules; returns null when none of the definitions is valid. */
    @Nullable
    private static CompiledRules compile(@NonNull List<RuleDefinition> definitions) {
        Rules rules = new Rules();
        Set<String> names = new HashSet<>();
        int index = 0;
        for (RuleDefinition definition : definitions) {
            index++;
            if (definition == null || definition.condition == null || definition.condition.trim().isEmpty()) {
                Timber.tag("ActivityProgress").w("Ignoring rule %d: no condition", index);
                continue;
            }
            ActivityProgressState state = ActivityProgressState.fromName(definition.state);
            if (state == null) {
                Timber.tag("ActivityProgress").w("Ignoring rule %d: unknown state '%s'", index, definition.state);
                continue;
            }
            String name = definition.name == null || definition.name.trim().isEmpty()
                    ? "rule_" + index : definition.name.trim();
            if (!names.add(name)) {
                name = name + "_" + index;
                names.add(name);
            }
            try {
                rules.register(new MVELRule()
                        .name(name)
                        .priority(definition.priority == null ? index : definition.priority)
                        .when(definition.condition)
                        .then("result.put('state', '" + state.name() + "');"));
            } catch (Exception e) {
                Timber.tag("ActivityProgress").w(e, "Ignoring rule '%s': invalid condition", name);
            }
        }
        return rules.isEmpty() ? null : new CompiledRules(rules);
    }

    /** The original evaluation, expressed as rules. */
    private static List<RuleDefinition> defaultDefinitions() {
        List<RuleDefinition> list = new ArrayList<>();
        list.add(definition("not_started", 1,
                "counts['" + NOT_VISITED + "'] != null && counts['" + NOT_VISITED + "'] >= total",
                ActivityProgressState.NOT_STARTED));
        list.add(definition("complete", 2,
                "(counts['" + NOT_VISITED + "'] == null || counts['" + NOT_VISITED + "'] == 0)"
                        + " && (counts['" + IN_PROGRESS + "'] == null || counts['" + IN_PROGRESS + "'] == 0)",
                ActivityProgressState.COMPLETE));
        list.add(definition("in_progress", 3, "true", ActivityProgressState.IN_PROGRESS));
        return list;
    }

    private static RuleDefinition definition(String name, int priority, String condition,
                                             ActivityProgressState state) {
        RuleDefinition definition = new RuleDefinition();
        definition.name = name;
        definition.priority = priority;
        definition.condition = condition;
        definition.state = state.name();
        return definition;
    }
}
