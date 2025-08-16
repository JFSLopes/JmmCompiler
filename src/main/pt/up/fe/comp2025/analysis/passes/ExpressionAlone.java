package pt.up.fe.comp2025.analysis.passes;

import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp.jmm.report.Stage;
import pt.up.fe.comp2025.analysis.AnalysisVisitor;
import pt.up.fe.comp2025.ast.Kind;

import java.beans.Expression;

public class ExpressionAlone extends AnalysisVisitor {
    @Override
    protected void buildVisitor() {
        addVisit(Kind.EXPRESSION, this::visitExpression);
    }

    // The expression will be alone if the parent is a method and the child is anything besides method call and object declaration
    private Void visitExpression(JmmNode node, SymbolTable table) {
        if (node.getParent().getKind().equals("Main") || node.getParent().getKind().equals("Method")) {
            if (!node.getChild(0).getKind().equals("DeclareObject") && !node.getChild(0).getKind().equals("MethodCall")) {
                String message = "Not a statement";
                this.addReport(Report.newError(Stage.SEMANTIC, node.getLine(), node.getColumn(), message, null));
                node.put("state", "explored");
            }
        }
        return null;
    }
}
