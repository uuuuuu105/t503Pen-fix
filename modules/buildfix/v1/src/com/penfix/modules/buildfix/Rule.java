package com.penfix.modules.buildfix;

/** 一条排障规则：命中多个 patterns 分数更高。 */
public final class Rule {

    public final String id;
    public final String title;
    public final String level;      // 高 / 中 / 低
    public final String[] patterns; // 小写匹配
    public final String cause;
    public final String[] steps;
    public final String[] cmds;

    public Rule(String id, String title, String level, String[] patterns,
                String cause, String[] steps, String[] cmds) {
        this.id = id;
        this.title = title;
        this.level = level;
        this.patterns = patterns;
        this.cause = cause;
        this.steps = steps;
        this.cmds = cmds;
    }
}
