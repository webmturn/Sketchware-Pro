package pro.sketchware.core.codegen;

import com.github.javaparser.StaticJavaParser;
import com.github.javaparser.ast.stmt.*;
import java.util.Arrays;
import java.util.List;

public class BlockReturnAnalyzer { // Taken from JavaCode2Blocks PR #1641

    private static final List<Class<?>> SUPPORTED_STATEMENTS =
            Arrays.asList(
                    ReturnStmt.class,
                    BreakStmt.class,
                    IfStmt.class,
                    SwitchStmt.class,
                    BlockStmt.class);

    private boolean hasAnyMissingReturn(Statement stmt) {
        return !alwaysReturns(stmt);
    }

    public boolean hasAnyMissingReturn(String eventCode) {
        try {
            BlockStmt body = StaticJavaParser.parseBlock("{" + eventCode + "}");
            for (Statement statement : body.getStatements()) {
                if (!SUPPORTED_STATEMENTS.contains(statement.getClass())) {
                    return false;
                }
            }
            return hasAnyMissingReturn(body);
        } catch (Exception e) {
            return false;
        }
    }

    private boolean alwaysReturns(Statement stmt) {
        if (stmt instanceof ReturnStmt) return true;
        if (stmt instanceof BreakStmt) return false;

        if (stmt instanceof BlockStmt block) {
            for (Statement statement : block.getStatements()) {
                if (alwaysReturns(statement)) return true;
            }
            return false;
        }

        if (stmt instanceof IfStmt ifStmt) {
            if (ifStmt.getElseStmt().isPresent()) {
                return alwaysReturns(ifStmt.getThenStmt())
                        && alwaysReturns(ifStmt.getElseStmt().get());
            } else {
                return false;
            }
        }

        if (stmt instanceof SwitchStmt switchStmt) {
            return switchAlwaysReturns(switchStmt);
        }

        return false;
    }

    private boolean switchAlwaysReturns(SwitchStmt statement) {
        List<SwitchEntry> entries = statement.getEntries();
        boolean hasDefault = false;
        // Check later cases first so a fall-through inherits a verified return path.
        for (int i = entries.size() - 1; i >= 0; i--) {
            SwitchEntry entry = entries.get(i);
            if (!caseAlwaysReturns(entry, i + 1 < entries.size())) return false;
            hasDefault |= entry.getLabels().isEmpty();
        }
        return hasDefault;
    }

    private boolean caseAlwaysReturns(SwitchEntry entry, boolean hasFollowingCase) {
        for (Statement statement : entry.getStatements()) {
            if (breaksSwitch(statement)) return false;
            if (alwaysReturns(statement)) return true;
        }
        return hasFollowingCase && entry.getType() == SwitchEntry.Type.STATEMENT_GROUP;
    }

    private boolean breaksSwitch(Statement statement) {
        if (statement instanceof BreakStmt) return true;
        if (statement instanceof BlockStmt block) {
            return block.getStatements().stream().anyMatch(this::breaksSwitch);
        }
        if (statement instanceof IfStmt branch) {
            return breaksSwitch(branch.getThenStmt())
                    || branch.getElseStmt().map(this::breaksSwitch).orElse(false);
        }
        // A nested switch or loop handles its own break statements.
        return false;
    }
}
