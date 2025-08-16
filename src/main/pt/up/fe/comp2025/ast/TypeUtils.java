package pt.up.fe.comp2025.ast;

import pt.up.fe.comp.jmm.analysis.table.Symbol;
import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.analysis.table.Type;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp2025.analysis.passes.TypeCheck;
import pt.up.fe.comp2025.symboltable.JmmSymbolTable;

import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Utility methods regarding types.
 */
public class TypeUtils {


    private final JmmSymbolTable table;

    public TypeUtils(SymbolTable table) {
        this.table = (JmmSymbolTable) table;
    }

    public static Type newIntType() {
        return new Type("int", false);
    }

    public static Type convertType(JmmNode typeNode) {
        var name = typeNode.get("name");
        var isArray = typeNode.get("isArray").equals("true");

        return new Type(name, isArray);
    }


    /**
     * Gets the {@link Type} of an arbitrary expression.
     *
     * @param expr
     * @return
     */
    public Type getExprType(JmmNode expr) {
        // After the semantic analysis all nodes will have the types stored as attributes
        if (expr.hasAttribute("type")) {
            return new Type(expr.get("type"), expr.get("isArray").equals("true"));
        } else {
            return new Type("No yet asserted", false);
        }
    }


    public static Type getType (SymbolTable symbolTable, String methodSignature, String varName){
        // Check local variables
        for (Symbol symbol : symbolTable.getLocalVariables(methodSignature)) {
            if (symbol.getName().equals(varName)) {
                return symbol.getType();
            }
        }

        // Check method parameters
        for (Symbol symbol : symbolTable.getParameters(methodSignature)) {
            if (symbol.getName().equals(varName)) {
                return symbol.getType();
            }
        }

        // Check class fields
        for (Symbol symbol : symbolTable.getFields()) {
            if (symbol.getName().equals(varName)) {
                return symbol.getType();
            }
        }

        return new Type("null", false);
    }

    public static String getScope (SymbolTable symbolTable, String methodSignature, String varName){
        // Check local variables
        for (Symbol symbol : symbolTable.getLocalVariables(methodSignature)) {
            if (symbol.getName().equals(varName)) {
                return methodSignature;
            }
        }

        // Check method parameters
        for (Symbol symbol : symbolTable.getParameters(methodSignature)) {
            if (symbol.getName().equals(varName)) {
                return methodSignature;
            }
        }

        // Check class fields
        for (Symbol symbol : symbolTable.getFields()) {
            if (symbol.getName().equals(varName)) {
                return symbolTable.getClassName();
            }
        }

        return "";
    }


    public static boolean isField(SymbolTable table, String varName, String methodName, JmmNode varRefExpr){
        // Check local variables
        for (Symbol symbol : table.getLocalVariables(methodName)) {
            if (symbol.getName().equals(varName)) {
                return false;
            }
        }

        // Check method parameters
        for (Symbol symbol : table.getParameters(methodName)) {
            if (symbol.getName().equals(varName)) {
                return false;
            }
        }

        if (varRefExpr == null) {   // When it is null, it cannot 100% be from a varRef that belongs to methodCall
            return true;
        }

        // Check if is a methodCall for an imported class
        var parent = varRefExpr.getParent();
        if (parent.getKind().equals("MethodCall") && varRefExpr.getParent().getChild(0).getIndexOfSelf() == varRefExpr.getIndexOfSelf()){
            if (table.getImports().contains(varName)){
                return false;
            } else if (table.getClassName().equals(varName) && parent.get("name").equals("main")){
                return false;
            }
        }

        return true;
    }


    public static Boolean isClassType(String name, SymbolTable symbolTable) {
        if (symbolTable.getClassName().equals(name)) {
            return true;
        } else if (symbolTable.getSuper().equals(name)) {
            return true;
        } else if (symbolTable.getImports().contains(name)) {
            return true;
        }
        return false;
    }

    /**
     * This method checks if the method call is valid (method exists and argument types match)
     * It receives if the last argument is a Varargs and is Type
     *
     * Returns the return type of the method:
     *          If valid:
     *      -> in case of imported method, type will be "import" as we cannot assert it
     *      -> in case it belongs to a super class, type will be "super" and can't be asserted
     *      -> for a class method, the return type will be the same of the method
     *          If invalid
     *      -> return null
     */
    public static Type methodCall(SymbolTable symbolTable, String className, String methodName, List<Type> callArgs) {
        /// className must be valid, either the class or an imported one or a super class
        if (!symbolTable.getClassName().equals(className) && !symbolTable.getImports().contains(className) && !symbolTable.getSuper().equals(className)) {
            return new Type("null", false);
        } else if (symbolTable.getImports().contains(className)) {
            /// If imported, then the call is always valid
            return new Type("imported", false);
        } else if (symbolTable.getSuper().equals(className)) {
            /// If is a super class instance, is always valid
            return new Type("super", false);
        }

        /// The class is valid and not imported nor super, so the method belongs to class or any super class or is invalid
        if (symbolTable.getMethods().contains(methodName)) {
            /// Check if call arguments match
            var expectedArgs = symbolTable.getParameters(methodName);

            if (!callArgs.isEmpty() && expectedArgs.isEmpty()) { //expects no args but received
                return new Type("null", false);
            }

            int expectedArgIndex = 0;
            boolean isVararg = false, invalid = false;
            for (int callArgIndex = 0; callArgIndex < callArgs.size(); callArgIndex++) {
                var callArgType = callArgs.get(callArgIndex);
                /// No more param but the call args haven't ended
                if (expectedArgIndex >= expectedArgs.size()) {
                    return new Type("null", false);
                }
                var expectedArgType = expectedArgs.get(expectedArgIndex).getType();
                if (expectedArgType.get("isVararg").equals("true")) {
                    /// If is vararg, it must be removed the isArray=true, so it works as expected
                    expectedArgType = new Type(expectedArgType.getName(), false);
                    expectedArgType.put("isVararg", "true");
                }

                /// If the argument is an array and the param a vararg with the same type, accept and stop (is the last param). Unless it already read element for the vararg
                if (!isVararg && callArgType.isArray() && expectedArgType.get("isVararg").equals("true") && (callArgType.getName().equals(expectedArgType.getName()) || callArgType.getName().equals("any"))) {
                    /// If the call arguments did not yet end, then is false
                    if (callArgIndex != callArgs.size() - 1) invalid = true;
                    break;
                }

                /// Same logic as in AssignStmt
                if (!TypeCheck.isSuperOrImported(callArgType)) {
                    /// 1st 2 if statements check if both are object or primitives
                    if (TypeUtils.isClassType(expectedArgType.getName(), symbolTable) && !TypeUtils.isClassType(callArgType.getName(), symbolTable)) {
                        return new Type("null", false);
                    } else if (!TypeUtils.isClassType(expectedArgType.getName(), symbolTable) && TypeUtils.isClassType(callArgType.getName(), symbolTable)) {
                        return new Type("null", false);
                    } else if (expectedArgType.getName().equals(symbolTable.getClassName()) && (symbolTable.getImports().contains(callArgType.getName()) || callArgType.getName().equals(symbolTable.getSuper()))) {
                        return new Type("null", false);
                    } else if (callArgType.getName().equals(symbolTable.getClassName()) && symbolTable.getImports().contains(expectedArgType.getName()) && !expectedArgType.getName().equals(symbolTable.getSuper())) {
                        return new Type("null", false);
                    } else if (!TypeUtils.isClassType(expectedArgType.getName(), symbolTable) && !TypeUtils.isClassType(callArgType.getName(), symbolTable) && !expectedArgType.equals(callArgType)) {
                        // If the received is a empty array and the expected is an array, then is valid
                        if (!(callArgType.getName().equals("any") && expectedArgType.isArray())) {
                            return new Type("null", false);
                        }
                    }
                }

                /// If is not a vararg, move pointer
                if (expectedArgType.get("isVararg").equals("false")) {
                    expectedArgIndex++;
                } else {
                    isVararg = true;
                }
            }

            // It will be valid if last element is a vararg or the index is out of range, and needs to be valid
            if ( ((expectedArgs.size() - 1 == expectedArgIndex && expectedArgs.get(expectedArgIndex).getType().get("isVararg").equals("true")) ||
                 (expectedArgs.size() == expectedArgIndex) ) &&
                  !invalid) {
                return symbolTable.getReturnType(methodName);
            }

        } else if (!symbolTable.getSuper().isEmpty()){
            /// If was super class, then call in valid
            return new Type("super", false);
        }

        return new Type("null", false);
    }

    public static String methodSignature(String methodName, List<Type> callArgs) {
        String args = callArgs.stream()
                .map(type -> type.getName() + (type.isArray() ? "[]" : ""))
                .collect(Collectors.joining(", "));

        return methodName + "(" + args + ")";
    }

    public static String getMethodName(JmmNode node) {
        JmmNode currentNode = node;
        /// Get the methods name
        while (currentNode != null) {
            if (currentNode.getKind().equals("Main") || currentNode.getKind().equals("Method")) {
                break;
            }
            currentNode = currentNode.getParent();
        }

        return currentNode != null ? currentNode.get("name") : null;
    }

    public static JmmNode getMethodNode(JmmNode node) {
        JmmNode currentNode = node;
        /// Get the methods name
        while (currentNode != null) {
            if (currentNode.getKind().equals("Main") || currentNode.getKind().equals("Method")) {
                break;
            }
            currentNode = currentNode.getParent();
        }

        return currentNode;
    }

    public static JmmNode getMethodNode(JmmNode node, String methodName) {
        JmmNode currentNode = node;
        /// Get the methods name using its name
        while (currentNode != null && !Objects.equals(currentNode.getKind(), Kind.CLASS_DECL.toString())) {
            currentNode = currentNode.getParent();
        }

        if (currentNode == null) return null;

        for (var child : currentNode.getChildren(Kind.METHOD_DECL)) {
            if (child.get("name").equals(methodName)) {
                return child;
            }
        }

        return null;
    }
}
