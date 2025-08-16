package pt.up.fe.comp2025.analysis.passes;

import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.analysis.table.Type;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp.jmm.report.Stage;
import pt.up.fe.comp2025.analysis.AnalysisVisitor;
import pt.up.fe.comp2025.ast.Kind;
import pt.up.fe.comp2025.ast.TypeUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * This class will store the type for each expr Node in "type", which means every rule containing expr must be visited
 * Each method works by visiting each expr and then get the type and store in the parent node.
 * It overloads the visit method to prevent re-explore nodes
 */
public class TypeCheck extends AnalysisVisitor {
    @Override
    public Void visit(JmmNode jmmNode, SymbolTable symbolTable) {
        if (jmmNode.hasAttribute("state") && jmmNode.get("state").equals("invalid")) {
            /// Skip nodes that were explored by other Pass and set as invalid
            return null;
        } else if (jmmNode.hasAttribute("state") && jmmNode.get("state").equals("explored")) {
            /// Skip already explored Stmt nodes
            return null;
        } else if (jmmNode.hasAttribute("type")) {
            /// Skip Expr nodes already visited
            return null;
        }
        // Return type
        this.getVisit(jmmNode).apply(jmmNode, symbolTable);

        for(JmmNode child : jmmNode.getChildren()) {
            this.visit(child, symbolTable);
        }

        return null;
    }

    @Override
    protected void buildVisitor() {
        addVisit(Kind.RETURN_STMT, this::visitReturnStmt);
        addVisit(Kind.IF_STMT, this::visitIfStmt);
        addVisit(Kind.WHILE_EXPR, this::visitWhile);
        addVisit(Kind.EXPRESSION, this::visitExpression);
        addVisit(Kind.ASSIGN_STMT, this::visitAssignStmt);
        addVisit(Kind.ASSIGN_STMT_ARRAY, this::visitAssignStmtArray);
        addVisit(Kind.BINARY_EXPR, this::visitBinaryExpr);
        addVisit(Kind.BINARY_EXPR_BOOL, this::visitBinaryExprBool);
        addVisit(Kind.BOOLEAN_EXPR, this::visitBooleanExpr);
        addVisit(Kind.ARRAY_INDEX, this::visitArrayIndex);
        addVisit(Kind.LENGTH, this::visitLength);
        addVisit(Kind.METHOD_CALL, this::visitMethodCall);
        addVisit(Kind.DECLARE_ARRAY, this::visitDeclareArray);
        addVisit(Kind.DECLARE_OBJECT, this::visitDeclareObject);
        addVisit(Kind.NEGATION, this::visitNegation);
        addVisit(Kind.PARENTHESIS, this::visitParenthesis);
        addVisit(Kind.ARRAY_VALUES, this::visitArrayValues);
        addVisit(Kind.INTEGER_LITERAL, this::visitIntegerLiteral);
        addVisit(Kind.BOOLEAN_LITERAL, this::visitBooleanLiteral);
        addVisit(Kind.VAR_REF_EXPR, this::visitVarRefExpr);
        addVisit(Kind.THIS_EXPR, this::visitThisExpr);
    }

    private Void visitReturnStmt(JmmNode returnStmt, SymbolTable table) {
        var methodName = TypeUtils.getMethodName(returnStmt);
        Type expectedType = table.getReturnType(methodName);
        Type returnType = this.visitExprWithOneExpr(returnStmt, table);

        boolean invalid = false;
        if (!isSuperOrImported(returnType)) { /// If type is super or imported, always accept
            /// 1st 2 if statements check if both are object or primitives
            if (TypeUtils.isClassType(expectedType.getName(), table) && !TypeUtils.isClassType(returnType.getName(), table)) {
                invalid = true;
            } else if (!TypeUtils.isClassType(expectedType.getName(), table) && TypeUtils.isClassType(returnType.getName(), table)) {
                invalid = true;
            } else if (expectedType.getName().equals(table.getClassName()) && (table.getImports().contains(returnType.getName()) || returnType.getName().equals(table.getSuper()))) {
                invalid = true;
            } else if (returnType.getName().equals(table.getClassName()) && table.getImports().contains(expectedType.getName()) && !expectedType.getName().equals(table.getSuper())) {
                invalid = true;
            } else if (!TypeUtils.isClassType(expectedType.getName(), table) && !TypeUtils.isClassType(returnType.getName(), table)) {
                if (!expectedType.equals(returnType) && !(returnType.getName().equals("any") && expectedType.isArray())) {
                    invalid = true;
                }
            }
        }

        if (invalid) {
            if (!returnType.getName().equals("null")){
                String message = String.format("Cannot return '%s' in a method that expects '%s'.", returnType, expectedType);
                this.addReport(Report.newError(Stage.SEMANTIC, returnStmt.getLine(), returnStmt.getColumn(), message, null));
            }
        }

        returnStmt.put("state", "explored");
        return null;
    }

    private Void visitIfStmt(JmmNode ifStmt, SymbolTable table) {
        return visitConditionalStmt(ifStmt, table);
    }

    private Void visitWhile(JmmNode whileStmt, SymbolTable table) {
        return visitConditionalStmt(whileStmt, table);
    }

    /**
     * Helper function to group the IF-ElSE and WHILE logic (they do exactly the same)
     */
    private Void visitConditionalStmt(JmmNode stmt, SymbolTable table) {
        var receivedType = this.visitExprWithOneExpr(stmt, table);
        var expectedType = new Type("boolean", false);

        /// Report if type is not valid (if null, no report is done because it was done by one of its children)
        if (!TypeCheck.isSuperOrImported(receivedType) && (!receivedType.equals(expectedType) && !receivedType.getName().equals("null"))) {
            String message = String.format("Expecting a boolean expression but got %s", receivedType);
            this.addReport(Report.newError(Stage.SEMANTIC, stmt.getLine(), stmt.getColumn(), message, null));
        }
        stmt.put("state", "explored");

        return null;
    }

    private Void visitExpression(JmmNode expression, SymbolTable table) {
        /// This node does not need to check anything
        var expr = expression.getChild(0);
        visit(expr, table);
        return null;
    }

    private Void visitAssignStmt(JmmNode assignStmt, SymbolTable table) {
        /// Check if variable type is the same as the expr
        var methodName = TypeUtils.getMethodName(assignStmt);
        var expectedType = TypeUtils.getType(table, methodName, assignStmt.get("name"));
        var receivedType = this.visitExprWithOneExpr(assignStmt, table);

        /*
         * When assigning objects, the following are invalid:
         *      -> Main class cannot receive any Object (1st If)
         *      -> Any class apart from the super class, cannot receive the main class (2nd If)
         *
         * When assigning variables that are not objects, the type must match (3rd If)
         */
        String message = "";

        if (!isSuperOrImported(receivedType)) { /// If type is super or imported, always accept
            /// 1st 2 if statements check if both are object or primitives
            if (TypeUtils.isClassType(expectedType.getName(), table) && !TypeUtils.isClassType(receivedType.getName(), table)) {
                message = String.format("Variable is an object (%s) but expression is a primitive type %s", expectedType, receivedType);
            } else if (!TypeUtils.isClassType(expectedType.getName(), table) && TypeUtils.isClassType(receivedType.getName(), table)) {
                message = String.format("Variable is a primitive type (%s) but expression is an object %s", expectedType, receivedType);
            } else if (expectedType.getName().equals(table.getClassName()) && (table.getImports().contains(receivedType.getName()) || receivedType.getName().equals(table.getSuper()))) {
                message = String.format("Object of type %s cannot be asserted as a super-type of %s", receivedType, expectedType);
            } else if (receivedType.getName().equals(table.getClassName()) && table.getImports().contains(expectedType.getName()) && !expectedType.getName().equals(table.getSuper())) {
                message = String.format("Object of type %s cannot be asserted as a super-type of %s", expectedType, receivedType);
            } else if (!TypeUtils.isClassType(expectedType.getName(), table) && !TypeUtils.isClassType(receivedType.getName(), table) && !receivedType.getName().equals("null") && !expectedType.equals(receivedType)) {
                message = String.format("Expecting expression of type %s but got %s", expectedType, receivedType);
            }
        }

        if (!message.isEmpty()) {
            this.addReport(Report.newError(Stage.SEMANTIC, assignStmt.getLine(), assignStmt.getColumn(), message, null));
        }
        assignStmt.put("state", "explored");

        return null;
    }

    /**
     * This node validate the following:
     *      - Variable is an array
     *      - 1st expr is an integer
     *      - 2nd expr has the same type as the variable (except being an array)
     */
    private Void visitAssignStmtArray(JmmNode assignStmtArray, SymbolTable table) {
        var varName = assignStmtArray.get("name");
        var methodName = TypeUtils.getMethodName(assignStmtArray);

        var types = this.visitExprWithTwoExpr(assignStmtArray, table);
        var type1 = types.get(0);
        var type2 = types.get(1);
        var expectedType = TypeUtils.getType(table, methodName, varName);

        boolean invalid = false;
        String message = "";
        if (!expectedType.isArray()){   // variable must be an array
            invalid = true;
            message = String.format("Expecting an array expression but got %s", expectedType);
        }
        if (!TypeCheck.isSuperOrImported(type1) && !type1.equals(new Type("int", false))){ // index must be integer
            if (invalid) {
                message = String.format(" and index must be integer, instead got %s", type1);
            } else {
                message = String.format("Index must be integer, instead got %s", type1);
            }
            invalid = true;
        }
        if (!TypeCheck.isSuperOrImported(type2) && !type2.getName().equals(expectedType.getName()) && type2.isArray()){ // assigment must have the same type as the variable
            if (invalid) {
                message = String.format(", and assigment must be %s, instead is %s", expectedType.getName(), type2.getName());
            } else {
                message = String.format("Assigment must be %s, instead is %s", expectedType.getName(), type2.getName());
            }
            invalid = true;
        }
        assignStmtArray.put("state", "explored");
        if (invalid) {
            this.addReport(Report.newError(Stage.SEMANTIC, assignStmtArray.getLine(), assignStmtArray.getColumn(), message, null));
        }

        return null;
    }

    private Void visitNegation(JmmNode negation, SymbolTable table) {
        var type = this.visitExprWithOneExpr(negation, table);

        if (type.equals(new Type("boolean", false)) || TypeCheck.isSuperOrImported(type)) {
            negation.put("type", "boolean");
        } else if (!type.getName().equals("null")) {
            String message = String.format("Expecting a boolean expression but got %s", type);
            this.addReport(Report.newError(Stage.SEMANTIC, negation.getLine(), negation.getColumn(), message, null));
            negation.put("type", "null");
        } else {
            negation.put("type", "null");
        }
        negation.put("isArray", "false");

        return null;
    }

    private Void visitBinaryExpr(JmmNode binaryExpr, SymbolTable table) {
        return visitBinaryExpressions(binaryExpr, table, "int", "int");
    }

    public Void visitBinaryExprBool(JmmNode binaryExprBool, SymbolTable table) {
        return visitBinaryExpressions(binaryExprBool, table, "int", "boolean");
    }

    private Void visitBooleanExpr(JmmNode booleanExpr, SymbolTable table) {
        return visitBinaryExpressions(booleanExpr, table, "boolean", "boolean");
    }

    /**
     * Helper method for the binary expressions (allows to reuse code)
     */
    private Void visitBinaryExpressions(JmmNode binaryExpr, SymbolTable table, String expectedTypeName, String returnType) {
        var types = this.visitExprWithTwoExpr(binaryExpr, table);
        var type1 = types.get(0);
        var type2 = types.get(1);
        var expectedType = new Type(expectedTypeName, false);

        boolean invalid = false;
        String message = "";
        if ((type1.equals(expectedType) || TypeCheck.isSuperOrImported(type1)) && (type2.equals(expectedType) || TypeCheck.isSuperOrImported(type2))) { // If types are equal to expected, success
            binaryExpr.put("type", returnType);
        } else if (!(type1.equals(expectedType) || TypeCheck.isSuperOrImported(type1)) && !type1.getName().equals("null")) { // When 1st expr does not match
            message += String.format("Left expression must be %s expression, but got %s. ", expectedTypeName, type1);
            invalid = true;
        } else if (!(type2.equals(expectedType) || TypeCheck.isSuperOrImported(type2)) && !type2.getName().equals("null")) { // When 2nd expr does not match
            message += String.format("Right expression must be a %s expression but got %s", expectedTypeName, type2);
            invalid = true;
        } else {
            invalid = true;
        }
        binaryExpr.put("isArray", "false");

        if (invalid) {
            binaryExpr.put("type", "null");
            this.addReport(Report.newError(Stage.SEMANTIC, binaryExpr.getLine(), binaryExpr.getColumn(), message, null));
        }
        return null;
    }

    private Void visitArrayIndex(JmmNode arrayIndex, SymbolTable table) {
        var types = this.visitExprWithTwoExpr(arrayIndex, table);
        var type1 = types.get(0);   // must be an array
        var type2 = types.get(1);   // must be an integer

        boolean invalid = false;
        String message = "";
        if (!type1.getName().equals("null") && !type1.isArray()){   // Is not an array
            invalid = true;
            message = String.format("Expecting an array, but got %s", type1);
        }
        if (!type2.equals(new Type("int", false))){     // The index is not an int
            if (invalid) message += " and ";
            message += String.format("index must be integer, instead is %s", type2);
            invalid = true;
        }
        arrayIndex.put("isArray", "false");

        if (invalid) {
            arrayIndex.put("type", "null");
            this.addReport(Report.newError(Stage.SEMANTIC, arrayIndex.getLine(), arrayIndex.getColumn(), message, null));
        } else {
            arrayIndex.put("type", type1.getName());
        }

        return null;
    }

    private Void visitLength(JmmNode length, SymbolTable table) {
        // ID must be length
        if (!length.get("name").equals("length")) {
            String message = "Length is the only field that can be directly accessed.";
            this.addReport(Report.newError(Stage.SEMANTIC, length.getLine(), length.getColumn(), message, null));
            length.put("type", "null");
            length.put("isArray", "false");
            return null;
        }

        var type = this.visitExprWithOneExpr(length, table);    // must be an array
        /// Must be an array and not null. If valid, the node will be an integer (size)
        if ((!type.getName().equals("null") && type.isArray()) || TypeCheck.isSuperOrImported(type)) {
            length.put("type", "int");
        } else {
            length.put("type", "null");
        }

        if (length.get("type").equals("null")) {
            String message = String.format("Expecting an array but got %s", type);
            this.addReport(Report.newError(Stage.SEMANTIC, length.getLine(), length.getColumn(), message, null));
        }
        length.put("isArray", "false");

        return null;
    }

    private Void visitMethodCall(JmmNode methodCall, SymbolTable table) {
        var expr1 = methodCall.getChild(0);

        /// Get the type of the 1st expr, must be either the class or an imported
        visit(expr1, table);
        Type type1 = new Type(expr1.get("type"), expr1.get("isArray").equals("true"));

        boolean invalid = false;
        String message = "";
        if (TypeCheck.isSuperOrImported(type1)){
            message = "Return type cannot be asserted.";
            invalid = true;
        } else if (type1.getName().equals("null")) {  // If null, report was already done
            invalid = true;
        } else if (!TypeUtils.isClassType(type1.getName(), table)) { // Deals element that are not class objects
            message = "Expected a class object but got a " + type1;
            invalid = true;
        }

        if (invalid) {
            if (!message.isEmpty()) this.addReport(Report.newError(Stage.SEMANTIC, methodCall.getLine(), methodCall.getColumn(), message, null));
            methodCall.put("type", "null");
            methodCall.put("isArray", "false");
            return null;
        }

        /// Stores all the calling types
        List<Type> callArgs = new ArrayList<>();
        for (int i = 1; i < methodCall.getChildren().size(); i++) {
            var arg = methodCall.getChild(i);

            visit(arg, table);

            var type = new Type(arg.get("type"), arg.get("isArray").equals("true"));
            callArgs.add(type);
        }
        /// Get the return type from the method call
        Type returnType = TypeUtils.methodCall(table, expr1.get("type"), methodCall.get("name"), callArgs);

        if (returnType.getName().equals("null")) {
            message = String.format("There is no method with signature %s.", TypeUtils.methodSignature(methodCall.get("name"), callArgs));
            this.addReport(Report.newError(Stage.SEMANTIC, methodCall.getLine(), methodCall.getColumn(), message, null));
        }

        methodCall.put("type", returnType.getName());
        methodCall.put("isArray", returnType.isArray() ? "true" : "false");

        return null;
    }

    private Void visitDeclareArray(JmmNode declareArray, SymbolTable table) {
        var type = this.visitExprWithOneExpr(declareArray, table);

        /// expr must be integer (size of the array)
        if (type.equals(new Type("int", false)) || TypeCheck.isSuperOrImported(type)) {
            declareArray.put("type", "int");
        } else {
            declareArray.put("type", "null");
        }

        if (declareArray.get("type").equals("null")) {
            String message = String.format("Expecting an integer but got %s", type);
            this.addReport(Report.newError(Stage.SEMANTIC, declareArray.getLine(), declareArray.getColumn(), message, null));
        }
        declareArray.put("isArray", "true");

        return null;
    }

    /**
     * Method that checks if object being declared belongs to:
     *      -> Extended class
     *      -> Class itself
     *      -> Import class
     *      -> Neither, meaning invalid
     */
    private Void visitDeclareObject(JmmNode declareObject, SymbolTable table) {
        String name = declareObject.get("name");
        if (TypeUtils.isClassType(name, table)) {  // Check it is a valid Class
            declareObject.put("type", name);
        } else {
            String message = String.format("%s is not a valid class name", declareObject.get("name"));
            this.addReport(Report.newError(Stage.SEMANTIC, declareObject.getLine(), declareObject.getColumn(), message, null));
            declareObject.put("type", "null");
        }
        declareObject.put("isArray", "false");
        return null;
    }

    private Void visitParenthesis(JmmNode parenthesis, SymbolTable table) {
        var expr = parenthesis.getChild(0);

        visit(expr, table);

        parenthesis.put("type", expr.get("type"));
        parenthesis.put("isArray", expr.get("isArray"));
        return null;
    }

    /**
     * Ensures all expressions in an array have the same type.
     */
    private Void visitArrayValues(JmmNode arrayValues, SymbolTable table) {

        Type expectedType = new Type("any", true);
        boolean valid = true;
        String message = "";
        for (var child : arrayValues.getChildren()) {

            visit(child, table);
            var childType = new Type(child.get("type"), child.get("isArray").equals("true"));

            if (expectedType.getName().equals("any")) {
                expectedType = childType;
            } else if (childType.isArray()) {   // Because only one-dimensional arrays are allowed, return error
                valid = false;
                message = String.format("Only 1-dimension arrays are allowed, but array contains a %s", childType);
            } else if (!expectedType.equals(childType)) {
                valid = false;
                message = "Array elements don't match";
                break;
            }
        }
        if (valid) {
            arrayValues.put("type", expectedType.getName());
        } else {
            this.addReport(Report.newError(Stage.SEMANTIC, arrayValues.getLine(), arrayValues.getColumn(), message, null));
            arrayValues.put("type", "null");
        }
        arrayValues.put("isArray", valid ? "true" : "false");

        return null;
    }

    private Void visitIntegerLiteral(JmmNode integerLiteral, SymbolTable table) {
        integerLiteral.put("type", "int");
        integerLiteral.put("isArray", "false");
        return null;
    }

    private Void visitBooleanLiteral(JmmNode booleanLiteral, SymbolTable table) {
        booleanLiteral.put("type", "boolean");
        booleanLiteral.put("isArray", "false");
        return null;
    }

    private Void visitVarRefExpr(JmmNode varRefExpr, SymbolTable table) {
        var methodName = TypeUtils.getMethodName(varRefExpr);
        var type = TypeUtils.getType(table, methodName, varRefExpr.get("value"));

        if (type.getName().equals("null")) {

            // If the variable does not exist, check if this varRef belongs to a methodCall and has the name of an imported class. Or is the main class calling the main method
            var parent = varRefExpr.getParent();
            var varRefName = varRefExpr.get("value");
            if (parent.getKind().equals("MethodCall") && parent.getChild(0).getIndexOfSelf() == varRefExpr.getIndexOfSelf()) {
                if (table.getImports().contains(varRefName)){
                    varRefExpr.put("type", varRefExpr.get("value"));
                    varRefExpr.put("isArray", "false");
                    return null;
                } else if (table.getClassName().equals(varRefName) && parent.get("name").equals("main")) {
                    varRefExpr.put("type", varRefExpr.get("value"));
                    varRefExpr.put("isArray", "false");
                    return null;
                }
            }

            String message = String.format("Couldn't find variable %s", varRefExpr.get("value"));
            this.addReport(Report.newError(Stage.SEMANTIC, varRefExpr.getLine(), varRefExpr.getColumn(), message, null));
        }
        varRefExpr.put("type", type.getName());
        varRefExpr.put("isArray", type.isArray() ? "true" : "false");

        return null;
    }

    private Void visitThisExpr(JmmNode thisExpr, SymbolTable table) {
        /// Check if is inside a static method
        if (Objects.requireNonNull(TypeUtils.getMethodName(thisExpr)).equals("main")) {
            String message = "Found 'this' inside a static method";
            this.addReport(Report.newError(Stage.SEMANTIC, thisExpr.getLine(), thisExpr.getColumn(), message, null));
            thisExpr.put("type", "null");
        } else {
            thisExpr.put("type", table.getClassName());
        }
        thisExpr.put("isArray", "false");
        return null;
    }

    // Helper methods to visit expression nodes and retrieve their types.
    private Type visitExprWithOneExpr(JmmNode node, SymbolTable table) {
        var expr = node.getChild(0);
        visit(expr, table);
        return new Type(expr.get("type"), expr.get("isArray").equals("true"));
    }

    // Helper methods to visit expression nodes and retrieve their types.
    private List<Type> visitExprWithTwoExpr(JmmNode node, SymbolTable table) {
        var expr1 = node.getChild(0);
        var expr2 = node.getChild(1);
        visit(expr1, table);
        visit(expr2, table);

        var type1 = new Type(expr1.get("type"), expr1.get("isArray").equals("true"));
        var type2 = new Type(expr2.get("type"), expr2.get("isArray").equals("true"));
        return Arrays.asList(type1, type2);
    }

    // Helper method that return true if the return type of expr is either imported or super
    public static boolean isSuperOrImported(Type expr) {
        return expr.getName().equals("super") || expr.getName().equals("imported");
    }
}
