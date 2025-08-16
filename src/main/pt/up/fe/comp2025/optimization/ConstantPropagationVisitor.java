package pt.up.fe.comp2025.optimization;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.ast.PreorderJmmVisitor;
import pt.up.fe.comp2025.ast.Kind;

import java.util.*;

public class ConstantPropagationVisitor extends PreorderJmmVisitor<Void, Void> {
    private boolean change = false;

    // <Key,Value> Key is a String that holds the variable's name and Value the literal value (will only hold propagatable variables)
    private Map<String,String> values = new HashMap<>();
    private int ifCounter = 0;

    public ConstantPropagationVisitor(){
        setDefaultValue(()->null);
    }

    public boolean getChange(){
        return change;
    }

    public void resetChange(){
        change = false;
    }

    @Override
    protected void buildVisitor() {
        addVisit(Kind.ASSIGN_STMT, this::visitAssignStmt);
        addVisit(Kind.VAR_REF_EXPR, this::visitVarRefExpr);
        addVisit(Kind.IF_STMT, this::visitIfStmt);
        addVisit(Kind.METHOD, this::changeMethodName);
        addVisit(Kind.MAIN, this::changeMethodName);
        addVisit(Kind.WHILE_EXPR, this::visitWhileExpr);
    }

    @Override
    public Void visit(JmmNode node, Void unused) {
        // Return type
        this.getVisit(node).apply(node, null);

        if (node.getKind().equals("IfStmt") || node.getKind().equals("WhileExpr")) {
            return null;
        }

        for(JmmNode child : node.getChildren()) {
            this.visit(child);
        }

        return null;
    }

    Void changeMethodName(JmmNode node, Void unused) {
        // Needs to reset the map as it entered a new scope
        values.clear();
        return null;
    }

    public Void visitVarRefExpr(JmmNode node, Void unused){
        String varName = node.get("value");

        if (values.containsKey(varName)) {
            String value = values.get(varName);
            if (value.equals("false") || value.equals("true")) {
                node.replace(OptUtils.createNode("boolean", value, "false",
                        new ArrayList<>(Arrays.asList("BooleanLiteral", "Expr"))));
            } else {
                node.replace(OptUtils.createNode("int", value, "false",
                        new ArrayList<>(Arrays.asList("IntegerLiteral", "Expr"))));
            }
            change = true;
        }
        return null;
    }

    Void visitAssignStmt(JmmNode node, Void unused){
        /*
         * Every single time it finds a declaration, needs to do the following:
         *      -> If it is a literal add or replace in the map
         *      -> If is not a literal and the variable is in the dictionary, remove it
         */
        JmmNode expr = node.getChild(0);
        visit(expr);
        String varName = node.get("name");

        if(!expr.getKind().equals("BooleanLiteral") && !expr.getKind().equals("IntegerLiteral") ){
            // If the variable is in the dictionary, remove it. If it is inside a IfStmt remove from IfStmt map.
            this.values.remove(varName);
        } else {
            this.values.put(varName, expr.get("value"));
        }

        return null;
    }

    /*
     * Handling IfStmt:
     *
     *  - `this.values` stores the current known literal values of variables within the method's scope.
     *    This reflects the latest state of constant propagation up to the current point in execution.
     *
     *  - We use a stack-like structure `ifVariables` to manage variable state during conditional branches.
     *    This allows us to handle nested if-statements without losing track of variable scopes.
     *
     *  - When entering an IfStmt:
     *      • If `ifVariables` is empty, we're entering the first (outermost) if-statement. We add `this.values`
     *        to the stack to store the latest known literals before any conditional branching occurs.
     *      • For both the `if` and `else` blocks, we push the top of the stack (`getLast()`), which holds the
     *        most recent literal values available, ensuring each branch works with the same initial state.
     *
     *  - After visiting each branch, we remove the top of the stack to discard any variable literals inferred
     *    within that block. Since we can’t determine at compile time which path will execute, we must treat
     *    any variable assignments inside branches as uncertain.
     *
     *  - Finally, `insideIfStmt` is set to false, indicating we're no longer within a conditional scope.
     */
    Void visitIfStmt(JmmNode node, Void unused){
        this.ifCounter++;

        // Visit the condition
        var cond = node.getChild(0);
        visit(cond);

        // Visit the if block
        var valuesCopy = new HashMap<>(this.values);
        var ifBlock = node.getChild(1);
        visit(ifBlock);
        this.values = new HashMap<>(valuesCopy);

        // Visit the else block
        var elseBlock = node.getChild(2);
        visit(elseBlock);
        this.values = new HashMap<>(valuesCopy);

        this.ifCounter--;

        // Remove variables changed inside the IfStmt
        Set<String> variablesIf = new HashSet<>();
        getWhileVariables(node, variablesIf);
        removeVariables(this.values, variablesIf);

        return null;
    }

    /**
     * Visits a While expression node and handles constant propagation accordingly.
     *
     * Main Idea:
     * Variables assigned anywhere inside a while loop—whether directly in the loop body or nested deeper (e.g., inside if statements or other loops)—cannot be reliably asserted at compile time.
     * This is because loops can execute multiple times, and their control flow is dynamic.
     *
     * For this reason, any such variable is removed from the current propagation map.
     *
     * In the case of nested while loops, each inner loop may affect the propagation variables of its outer loops.
     * Therefore, we track variable assignments per loop and handle propagation carefully to avoid incorrect assumptions across nested scopes.
     */
    Void visitWhileExpr(JmmNode node, Void unused) {

        Set<String> variablesWhile = new HashSet<>();
        getWhileVariables(node, variablesWhile);                        // Collect all variables assigned inside the while body (recursively)

        // Remove variables that are modified inside the while from the propagation map
        removeVariables(this.values, variablesWhile);

        // Backup current propagation state before visiting loop body
        var currentPropagationVariables = new HashMap<>(this.values);
        visit(node.getChild(0));    // Visit the condition. It is considered to be inside the while because the values might depend on the cycle
        visit(node.getChild(1));    // Visit the while body
        this.values = currentPropagationVariables; // Restore propagation state after visit

        return null;
    }


    private void removeVariables(Map<String,String> map, Set<String> variables){
        for (String var : variables){
            map.remove(var);
        }
    }


    private void getWhileVariables(JmmNode node, Set<String> variablesWhile){
        for (var child : node.getChildren()){
            if(child.getKind().equals("AssignStmt")){
                variablesWhile.add(child.get("name"));
            }
            getWhileVariables(child, variablesWhile);
        }
    }
}
