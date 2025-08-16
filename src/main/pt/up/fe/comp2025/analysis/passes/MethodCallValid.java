package pt.up.fe.comp2025.analysis.passes;

import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp.jmm.report.Stage;
import pt.up.fe.comp2025.analysis.AnalysisVisitor;
import pt.up.fe.comp2025.ast.Kind;

public class MethodCallValid extends AnalysisVisitor {
    @Override
    protected void buildVisitor() {
        addVisit(Kind.METHOD_CALL, this::visitMethodCall);
    }

    // This method will check that a call for an imported method is used only in returnStmt, Expression or Assignments
    private Void visitMethodCall(JmmNode node, SymbolTable table) {
        var expr = node.getChild(0);
        if (expr.get("type").equals("null")) return null;   // Nothing to be done as the report was already made

        // Check if the method is an imported one
        if (expr.get("type").equals("imported") || expr.get("type").equals("super") || table.getImports().contains(expr.get("type"))) {
            // Check if the parent node is allowed
            switch (node.getParent().getKind()) {
                case "AssignStmt", "AssignStmtArray", "Expression", "ReturnStmt":
                    break;
                default:
                    String message = String.format("MethodCall cannot be used with a parent of %s.", node.getParent().getKind());
                    this.addReport(Report.newError(Stage.SEMANTIC, node.getLine(), node.getColumn(), message, null));
                    break;
            }
        }

        return null;
    }
}
