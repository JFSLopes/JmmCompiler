package pt.up.fe.comp2025.analysis.passes;

import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp.jmm.report.Stage;
import pt.up.fe.comp2025.analysis.AnalysisVisitor;
import pt.up.fe.comp2025.ast.Kind;
import pt.up.fe.comp2025.ast.TypeUtils;
import pt.up.fe.specs.util.SpecsCheck;

/**
 * Checks if the type of the expression in a return statement is compatible with the method return type.
 *
 * @author JBispo
 */
public class UndeclaredVariable extends AnalysisVisitor {

    private String currentMethod;

    @Override
    public void buildVisitor() {
        addVisit(Kind.METHOD, this::visitMethodDecl);
        addVisit(Kind.MAIN, this::visitMethodDecl);
        addVisit(Kind.VAR_REF_EXPR, this::visitVarRefExpr);
        addVisit(Kind.ASSIGN_STMT, this::visitAssign);
        addVisit(Kind.ASSIGN_STMT_ARRAY, this::visitAssign);
    }

    private Void visitMethodDecl(JmmNode method, SymbolTable table) {
        currentMethod = method.get("name");
        return null;
    }

    private Void visitVarRefExpr(JmmNode varRefExpr, SymbolTable table) {
        SpecsCheck.checkNotNull(currentMethod, () -> "Expected current method to be set");

        // Check if exists a parameter or variable declaration with the same name as the variable reference
        var varRefName = varRefExpr.get("value");
        // Var is a parameter, return
        if (table.getParameters(currentMethod).stream()
                .anyMatch(param -> param.getName().equals(varRefName))) {
            return null;
        }

        // Var is a declared variable, return
        if (table.getLocalVariables(currentMethod).stream()
                .anyMatch(varDecl -> varDecl.getName().equals(varRefName))) {
            return null;
        }

        // Var is a field
        for (var field : table.getFields()){
            if (field.getName().equals(varRefName)){
                return null;
            }
        }

        // Check if the varRef belong to a method call and that varRef has the same name as the imported class, in which case is considered valid. Or varRef references the main class and is calling main
        var parent = varRefExpr.getParent();
        if (parent.getKind().equals("MethodCall") && varRefExpr.getParent().getChild(0).getIndexOfSelf() == varRefExpr.getIndexOfSelf()){
            if (table.getImports().contains(varRefName)){
                return null;
            } else if (table.getClassName().equals(varRefName) && parent.get("name").equals("main")){
                return null;
            }
        }

        // Create error report
        var message = String.format("Variable '%s' does not exist.", varRefName);
        varRefExpr.put("type", "null");
        varRefExpr.put("isArray", "false");
        addReport(Report.newError(
                Stage.SEMANTIC,
                varRefExpr.getLine(),
                varRefExpr.getColumn(),
                message,
                null)
        );

        return null;
    }

    private Void visitAssign(JmmNode assign, SymbolTable table) {
        /// Check if the variables were initialized
        var type = TypeUtils.getType(table, this.currentMethod, assign.get("name"));

        if (type.getName().equals("null")) {
            String message = String.format("Variable '%s' was never initialized.", assign.get("name"));
            this.addReport(Report.newError(Stage.SEMANTIC, assign.getLine(), assign.getColumn(), message, null));

            /// Add only in case of failure, to prevent a cut in the next phase
            assign.put("type", type.getName());
            assign.put("isArray", type.isArray() ? "true" : "false");
        }

        return null;
    }


}
