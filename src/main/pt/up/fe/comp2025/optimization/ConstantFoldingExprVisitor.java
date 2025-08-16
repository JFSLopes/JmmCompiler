package pt.up.fe.comp2025.optimization;

import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.ast.JmmNodeImpl;
import pt.up.fe.comp.jmm.ast.PostorderJmmVisitor;
import pt.up.fe.comp2025.ast.Kind;
import java.util.ArrayList;
import java.util.Arrays;


public class ConstantFoldingExprVisitor extends PostorderJmmVisitor<Void, Void> {
    private boolean change = false;

    public ConstantFoldingExprVisitor() {
        setDefaultValue(() -> null);
    }

    public boolean getChange() {
        return change;
    }

    public void resetChange() {
        this.change = false;
    }

    @Override
    protected void buildVisitor() {
        addVisit(Kind.BINARY_EXPR, this::visitBinaryExpr);
        addVisit(Kind.BINARY_EXPR_BOOL, this::visitBinaryExprBool);
        addVisit(Kind.BOOLEAN_EXPR, this::visitBooleanExpr);
    }


    Void visitBinaryExpr(JmmNode node, Void unused) {
        int result = 0;
        String operator = node.get("op");
        JmmNode left = node.getChild(0);
        JmmNode right = node.getChild(1);
        if (left.getKind().equals("IntegerLiteral") && right.getKind().equals("IntegerLiteral")) {
            int left_value = Integer.parseInt(left.get("value"));
            int right_value = Integer.parseInt(right.get("value"));
            switch (operator) {
                case "*":
                    result = left_value * right_value;
                    break;
                case "+":
                    result = left_value + right_value;
                    break;
                case "-":
                    result = left_value - right_value;
                    break;
                case "/":
                    result = left_value / right_value;
                    break;
            }
            JmmNode folded = new JmmNodeImpl(new ArrayList<>(Arrays.asList("IntegerLiteral", "Expr")));
            folded.put("value", Integer.toString(result));
            folded.put("type", "int");
            folded.put("isArray", "false");
            node.replace(folded);
            change = true;
        }
        return null;
    }


    Void visitBooleanExpr(JmmNode node, Void unused) {
        JmmNode left = node.getChild(0);
        JmmNode right = node.getChild(1);
        if (left.getKind().equals("BooleanLiteral") && right.getKind().equals("BooleanLiteral")) {
            boolean left_value = left.get("value").equals("true");
            boolean right_value = right.get("value").equals("true");
            boolean result = left_value && right_value;
            JmmNode folded = new JmmNodeImpl(new ArrayList<>(Arrays.asList("BooleanLiteral", "Expr")));
            folded.put("value", Boolean.toString(result));
            folded.put("type", "boolean");
            folded.put("isArray", "false");
            node.replace(folded);
            change = true;
        }
        return null;
    }

    Void visitBinaryExprBool(JmmNode node, Void unused) {
        boolean result = false;
        String operator = node.get("op");
        JmmNode left = node.getChild(0);
        JmmNode right = node.getChild(1);
        if (left.getKind().equals("IntegerLiteral") && right.getKind().equals("IntegerLiteral")) {
            int left_value = Integer.parseInt(left.get("value"));
            int right_value = Integer.parseInt(right.get("value"));
            switch (operator) {
                case "<":
                    result = left_value < right_value;
                    break;
                case ">":
                    result = left_value > right_value;
                    break;
                case "<=":
                    result = left_value <= right_value;
                    break;
                case ">=":
                    result = left_value >= right_value;
                    break;
            }
            JmmNode folded = new JmmNodeImpl(new ArrayList<>(Arrays.asList("BooleanLiteral", "Expr")));
            folded.put("value", Boolean.toString(result));
            folded.put("type", "boolean");
            folded.put("isArray", "false");
            node.replace(folded);
            change = true;
        }
        return null;
    }
}
