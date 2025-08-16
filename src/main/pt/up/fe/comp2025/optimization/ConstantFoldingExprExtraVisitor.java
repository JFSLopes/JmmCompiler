package pt.up.fe.comp2025.optimization;

import pt.up.fe.comp.jmm.analysis.JmmSemanticsResult;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.ast.JmmNodeImpl;
import pt.up.fe.comp.jmm.ast.PostorderJmmVisitor;
import pt.up.fe.comp2025.ast.Kind;

import java.util.ArrayList;
import java.util.Arrays;

public class ConstantFoldingExprExtraVisitor extends PostorderJmmVisitor<Void,Void> {

    private boolean change = true;

    public void extraOptimizations(JmmSemanticsResult semanticsResult){
        while (change){
            change = false;
            visit(semanticsResult.getRootNode());

        }

    }

    @Override
    protected void buildVisitor() {
        setDefaultValue(() -> null);
        //extra optimizations
        addVisit(Kind.NEGATION, this::visitNegation);
        addVisit(Kind.PARENTHESIS, this::visitParenthesis);
        addVisit(Kind.IF_STMT, this::visitIfStmt);
        addVisit(Kind.WHILE_EXPR, this::visitWhileExpr);
    }

    Void visitNegation(JmmNode node, Void unused){
        JmmNode child = node.getChild(0);
        if(child.getKind().equals("BooleanLiteral")){
            boolean value = Boolean.parseBoolean(child.get("value"));
            JmmNode folded = new JmmNodeImpl(new ArrayList<>(Arrays.asList("BooleanLiteral","Expr")));
            folded.put("value",Boolean.toString(!value));
            folded.put("type", "boolean");
            folded.put("isArray","false");
            node.replace(folded);
            change = true;

        }
        return null;
    }

    Void visitParenthesis(JmmNode node, Void unused){
        JmmNode child = node.getChild(0);
        if(child.getKind().equals("BooleanLiteral") || child.getKind().equals("IntegerLiteral") || child.getKind().equals("VarRefExpr")){
            node.replace(child);
            change = true;
        }
        return null;
    }

    Void visitIfStmt(JmmNode node, Void unused){
        JmmNode child = node.getChild(0);
        if(child.getKind().equals("BooleanLiteral")){
            if(child.get("value").equals("true")){
                node.replace(node.getChild(1)); // Changing the if with the first statement
            }
            else node.replace(node.getChild(2)); // The expression was evaluated as false, changing the if statement with the else statement
            change = true;
        }
        return null;
    }

    Void visitWhileExpr(JmmNode node, Void unused){
        JmmNode child = node.getChild(0);
        if(child.getKind().equals("BooleanLiteral")){
            if(child.get("value").equals("false")){
                node.delete();
                change = true;
            }
        }
        return null;
    }

}
