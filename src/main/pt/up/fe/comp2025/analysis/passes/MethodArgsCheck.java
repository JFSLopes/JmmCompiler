package pt.up.fe.comp2025.analysis.passes;

import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp.jmm.report.Stage;
import pt.up.fe.comp2025.analysis.AnalysisVisitor;
import pt.up.fe.comp2025.ast.Kind;
import pt.up.fe.comp2025.ast.TypeUtils;

public class MethodArgsCheck extends AnalysisVisitor {

    @Override
    protected void buildVisitor() {
        addVisit(Kind.MAIN, this::visitMain);
        addVisit(Kind.METHOD, this::visitMethod);
        addVisit(Kind.ASSIGN_STMT, this::visitAssignStmt);
        addVisit(Kind.ASSIGN_STMT_ARRAY, this::visitAssignStmt);
        addVisit(Kind.VAR_REF_EXPR, this::visitVarRefExpr);
    }

    private Void visitMain(JmmNode main, SymbolTable symbolTable) {
        ///  Check if the method is called 'main'
        if (!main.get("name").equals("main")) {
            String message = "Found static method which is not named main.";
            this.addReport(Report.newError(Stage.SEMANTIC, main.getLine(), main.getColumn(), message, null));
            main.put("state", "explored");
            return null;
        }

        /// Return type must be void and static and param an array of strings and
        var returnType = main.getChild(0);

        String message = "main method must be ";
        boolean addReport = false;
        if (!returnType.get("name").equals("void")){
            addReport = true;
            message += "void";
        }

        if (main.get("isStatic").equals("false")){
            if (addReport) {
                message += " and static";
            } else {
                message += "static";
            }
            addReport = true;
        }

        var paramType = main.getChild(1).getChild(0);
        if (!paramType.get("name").equals("String") || !paramType.get("isArray").equals("true")){
            if (addReport) {
                message += " and the parameter must be an array of strings";
            } else {
                message = "Parameter of main method must be an array of strings";
            }
            addReport = true;
        }
        if (addReport) {
            this.addReport(Report.newError(Stage.SEMANTIC, main.getLine(), main.getColumn(), message, null));
        }

        return null;
    }

    private Void visitMethod(JmmNode method, SymbolTable symbolTable) {
        checkVarargsPlacedCorrectly(method);

        /// Javamm does not allow for void methods
        var returnType = method.getChild(0);
        if (returnType.get("name").equals("void")){
            String message = "Method cannot be void";
            this.addReport(Report.newError(Stage.SEMANTIC, method.getLine(), method.getColumn(), message, null));
        }

        return null;
    }

    private void checkVarargsPlacedCorrectly(JmmNode method) {
        var params = method.getChildren(Kind.PARAM);
        int numParams = params.size();
        int numVarargs = 0;

        String message = "";
        for (int i = 0; i < numParams; i++) {
            var param = params.get(i);
            var type = param.getChild(0);

            /// If as varargs and not the last element, throw error (numVarargs == 0 makes sure it only throws once)
            if (type.get("isVararg").equals("true") && i < numParams - 1 && numVarargs == 0) {
                message = "Varargs parameters must be at the end of the method";
            }

            if (type.get("isVararg").equals("true")){
                numVarargs++;
            }
        }

        if (numVarargs > 1) {
            message += " and must be at most once per method";
        }

        if (numVarargs > 0 && !message.isEmpty()) {
            this.addReport(Report.newError(Stage.SEMANTIC, method.getLine(), method.getColumn(), message, null));
            method.put("state", "invalid");
        }
    }

    /// Checks if no static method uses field variables
    private Void visitAssignStmt(JmmNode assignStmt, SymbolTable symbolTable) {
        String varName = assignStmt.get("name");
        String methodName = TypeUtils.getMethodName(assignStmt);

        // If static, variable needs to be either local or a param. No need to check if is valid, because UndeclaredVariable ensures that
        for (var variable : symbolTable.getLocalVariables(methodName)) {
            if (variable.getName().equals(varName)) {
                return null;
            }
        }

        for (var variable : symbolTable.getParameters(methodName)) {
            if (variable.getName().equals(varName)) {
                return null;
            }
        }

        JmmNode methodNode = TypeUtils.getMethodNode(assignStmt);
        if (methodNode.get("isStatic").equals("true")) {
            String message = String.format("Found a field inside the static method '%s'", methodName);
            this.addReport(Report.newError(Stage.SEMANTIC, assignStmt.getLine(), assignStmt.getColumn(), message, null));
            assignStmt.put("state", "explored");    /// Prevents revisit in other passes
        }

        return null;
    }

    private Void visitVarRefExpr(JmmNode varRefExpr, SymbolTable symbolTable) {
        String varName = varRefExpr.get("value");
        String methodName = TypeUtils.getMethodName(varRefExpr);

        // If static, variable needs to be either local or a param. No need to check if is valid, because UndeclaredVariable ensures that
        for (var variable : symbolTable.getLocalVariables(methodName)) {
            if (variable.getName().equals(varName)) {
                return null;
            }
        }

        for (var variable : symbolTable.getParameters(methodName)) {
            if (variable.getName().equals(varName)) {
                return null;
            }
        }

        // Check if the varRef belong to a method call and that varRef has the same name as the imported class, in which case is considered valid
        if (varRefExpr.getParent().getKind().equals("MethodCall") && varRefExpr.getParent().getChild(0).getIndexOfSelf() == varRefExpr.getIndexOfSelf() && (symbolTable.getImports().contains(varName) || symbolTable.getClassName().equals(varName))) {
            return null;
        }

        JmmNode methodNode = TypeUtils.getMethodNode(varRefExpr);
        if (methodNode.get("isStatic").equals("true")) {
            String message = String.format("Found a field inside the static method '%s'", methodName);
            this.addReport(Report.newError(Stage.SEMANTIC, varRefExpr.getLine(), varRefExpr.getColumn(), message, null));
        }

        return null;
    }
}
