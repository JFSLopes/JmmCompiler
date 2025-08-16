package pt.up.fe.comp2025.analysis.passes;

import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.analysis.table.Type;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp2025.analysis.AnalysisVisitor;
import pt.up.fe.comp2025.ast.Kind;
import pt.up.fe.comp2025.ast.TypeUtils;

public class StaticCalls extends AnalysisVisitor {

    @Override
    protected void buildVisitor() {
        addVisit(Kind.METHOD_CALL, this::visitMethodCall);
    }

    private Void visitMethodCall(JmmNode node, SymbolTable table) {
        // If it is calling a static method using an object, change to the class name
        var variable = node.getChild(0);
        if (!variable.getKind().equals("VarRefExpr")) return null;

        String variableName = variable.get("value");
        Type type = TypeUtils.getType(table, TypeUtils.getMethodName(node), variableName);
        if (type.getName().equals("null")) return null; // means "variable" is a class name, so no point in continue

        // Check if method is static, we can only assert that if it belongs to main class
        if (!type.getName().equals(table.getClassName())) return null;

        var methodNode = TypeUtils.getMethodNode(node, node.get("name"));
        if (methodNode == null || methodNode.get("isStatic").equals("false")) return null;

        // Change the object for the classname
        variable.put("value", table.getClassName());

        return null;
    }
}
