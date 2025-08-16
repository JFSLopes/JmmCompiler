package pt.up.fe.comp2025.transform;

import pt.up.fe.comp.jmm.analysis.table.Symbol;
import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.analysis.table.Type;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.ast.PreorderJmmVisitor;
import pt.up.fe.comp2025.ast.Kind;
import pt.up.fe.comp2025.ast.TypeUtils;

import java.util.List;

public class SyntaxNormalizer extends PreorderJmmVisitor<SymbolTable, Void> {
    @Override
    protected void buildVisitor() {
        setDefaultValue(() -> null);

        addVisit(Kind.METHOD, this::visitMethod);
        addVisit(Kind.METHOD_CALL, this::visitMethodCall);

        // The purpose of these 2 is to replace the super or imported types for the variable type. Only assign can call unknown methods, so they are the only ones with possible 'imported' or 'super' types
        addVisit(Kind.ASSIGN_STMT, this::visitAssignStmt);
        addVisit(Kind.ASSIGN_STMT_ARRAY, this::visitAssignStmtArray);

        // The purpose of this one, is to replace the super or imported with the method return type
        addVisit(Kind.RETURN_STMT, this::visitReturnStmt);

        // The purpose is to remove the "any" when the array is empty
        addVisit(Kind.ARRAY_VALUES, this::visitArrayValues);
    }

    // Will transform, if exists, the last vararg into an array
    private Void visitMethod(JmmNode node, SymbolTable table) {
        List<Symbol> params = table.getParameters(node.get("name"));
        if (!params.isEmpty() && params.getLast().getType().get("isVararg").equals("true")) {
            JmmNode varargType = node.getChildren(Kind.PARAM).getLast().getChild(0);
            NormalizerUtils.varargToArray(varargType);
        }
        return null;
    }

    // Will make all calls to varargs using a sequence of values into an array ( foo(1,2,3) => foo([1,2,3]) )
    private Void visitMethodCall(JmmNode node, SymbolTable table) {
        NormalizerUtils.callWithVarargsToArray(node, table);
        return null;
    }

    private Void visitAssignStmt(JmmNode node, SymbolTable table) {
        // If expr is 'super' or 'imported' then it means the type should be the same as the variable
        var expr = node.getChild(0);

        if (expr.get("type").equals("super") || expr.get("type").equals("imported")) {
            Type varType = TypeUtils.getType(table, TypeUtils.getMethodName(node), node.get("name"));
            expr.put("type", varType.getName());
            expr.put("isArray", varType.isArray() ? "true" : "false");
        }
        return null;
    }

    private Void visitAssignStmtArray(JmmNode node, SymbolTable table) {
        // If expr is 'super' or 'imported' then it means the type should be the same as the variable
        var expr = node.getChild(1);

        if (expr.get("type").equals("super") || expr.get("type").equals("imported")) {
            Type varType = TypeUtils.getType(table, TypeUtils.getMethodName(node), node.get("name"));
            expr.put("type", varType.getName());
            expr.put("isArray", "false");
        }
        return null;
    }

    private Void visitReturnStmt(JmmNode node, SymbolTable table) {
        // If expr is 'super' or 'imported' then it means the type should be the same as the function return type
        var expr = node.getChild(0);

        if (expr.get("type").equals("super") || expr.get("type").equals("imported")) {
            Type returnType = table.getReturnType(TypeUtils.getMethodName(node));
            expr.put("type", returnType.getName());
            expr.put("isArray", returnType.isArray() ? "true" : "false");
        }

        return null;
    }

    private Void visitArrayValues(JmmNode node, SymbolTable table) {
        if (node.get("type").equals("any")) {
            node.put("type", "int");
            node.put("isArray", "true");
        }
        return null;
    }
}
