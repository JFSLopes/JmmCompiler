package pt.up.fe.comp2025.symboltable;

import pt.up.fe.comp.jmm.analysis.table.Symbol;
import pt.up.fe.comp.jmm.analysis.table.Type;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp.jmm.report.Stage;
import pt.up.fe.comp2025.ast.Kind;
import pt.up.fe.comp2025.ast.TypeUtils;
import pt.up.fe.specs.util.SpecsCheck;

import java.io.PrintStream;
import java.util.*;

import static pt.up.fe.comp2025.ast.Kind.*;

public class JmmSymbolTableBuilder {

    // In case we want to already check for some semantic errors during symbol table building.
    private List<Report> reports;

    public List<Report> getReports() {
        return reports;
    }

    private static Report newError(JmmNode node, String message) {
        return Report.newError(
                Stage.SEMANTIC,
                node.getLine(),
                node.getColumn(),
                message,
                null);
    }

    public JmmSymbolTable build(JmmNode root) {

        reports = new ArrayList<>();
        var classDecl = root.getChildren(CLASS_DECL).getFirst();
        SpecsCheck.checkArgument(Kind.CLASS_DECL.check(classDecl), () -> "Expected a class declaration: " + classDecl);
        /// Holds the class name
        String className = classDecl.get("name");
        /// Holds the Super class name, if any
        String superClass = buildExtendedClass(classDecl);
        /// Holds all the methods the class has
        List<String> methods = buildMethods(classDecl);
        /// Holds all the class fields
        List<Symbol> fields = buildFields(classDecl);
        /// For each method, holds the return type
        Map<String, Type> returnTypes = buildReturnTypes(classDecl);
        /// For each method, holds the params it has
        Map<String, List<Symbol>> params = buildParams(classDecl);
        /// Holds all the local variables for each method
        Map<String, List<Symbol>> locals = buildLocals(classDecl);
        ///  Holds all the imports made
        List<String> imports = buildImports(root);

        /// Check if all variables that share a scope have different names
        variableScopeChecker(fields);
        variableTypeChecker(params, true);
        variableTypeChecker(locals, false);
        paramsAndLocalsAreUnique(locals, params);

        /// Check if all methods name are unique
        this.methodNameChecker(methods);

        /// Check if the super class is imported
        this.superImported(superClass, imports);

        return new JmmSymbolTable(className, methods, fields, superClass, returnTypes, params, locals, imports);
    }

    /**
     * Check if the super class is imported
     */
    private void superImported(String superClass, List<String> imports) {
        if (superClass.isEmpty()) return;

        if (imports.contains(superClass)) return;
        String message = String.format("Super class %s was not imported", superClass);
        this.reports.add(Report.newError(Stage.SYNTATIC, -1, -1, message, null));
    }

    /**
     * Will check if all variables in the same scope have different names
     */
    private void variableScopeChecker(List<Symbol> variables){
        Set<String> seenNames = new HashSet<>();
        for (Symbol variable : variables) {
            String varName = variable.getName();
            if (seenNames.contains(varName)) {
                String message = "Different fields with the same name are not allowed";
                this.reports.add(Report.newError(Stage.SEMANTIC, -1, -1, message, null));
                return;
            }
            seenNames.add(varName);
        }
    }

    /**
     * Will check if params or local variables from each method have different names
     */
    private void variableTypeChecker(Map<String, List<Symbol>> variables, boolean isParams){
        for (Map.Entry<String, List<Symbol>> entry : variables.entrySet()) {
            String methodName = entry.getKey();
            List<Symbol> symbols = entry.getValue();

            Set<String> seenNames = new HashSet<>();
            for (Symbol symbol : symbols) {
                String varName = symbol.getName();
                if (seenNames.contains(varName)) {
                    String message = (isParams ? "Parameters" : "Local variables") +
                            " in method '" + methodName + "' have duplicate names.";
                    this.reports.add(Report.newError(Stage.SEMANTIC, -1, -1, message, null));
                    return;
                }
                seenNames.add(varName);
            }
        }
    }


    /**
     * Check if the params and local variables of a method are unique.
     */
    private void paramsAndLocalsAreUnique(Map<String, List<Symbol>> params, Map<String, List<Symbol>> locals) {
        for (Map.Entry<String, List<Symbol>> entry : params.entrySet()) {
            String methodName = entry.getKey();

            if (!locals.containsKey(methodName)) {
                // Skip if no locals for this method
                continue;
            }

            List<Symbol> paramSymbols = entry.getValue();
            List<Symbol> localSymbols = locals.get(methodName);

            // Use a Set to track all variable names
            Set<String> allNames = new HashSet<>();

            for (Symbol s : paramSymbols) {
                allNames.add(s.getName());
            }

            for (Symbol s : localSymbols) {
                allNames.add(s.getName());
            }

            int totalDeclared = paramSymbols.size() + localSymbols.size();

            if (allNames.size() != totalDeclared) {
                String message = "Method '" + methodName + "' has duplicate names between params and locals.";
                this.reports.add(Report.newError(Stage.SEMANTIC, -1, -1, message, null));
            }
        }
    }


    /**
     * Checks if all methods name are unique
     */
    private void methodNameChecker(List<String> methods) {
        Set<String> seenNames = new HashSet<>();
        for (String methodName : methods) {
            if (seenNames.contains(methodName)) {
                String message = "Method '" + methodName + "' has more than one definition.";
                this.reports.add(Report.newError(Stage.SEMANTIC, -1, -1, message, null));
                return;
            }
            seenNames.add(methodName);
        }
    }


    private Map<String, Type> buildReturnTypes(JmmNode classDecl) {
        Map<String, Type> map = new HashMap<>();

        ///  Get each method from the class
        for (var method : classDecl.getChildren(METHOD_DECL)) {
            var methodName = method.get("name");
            ///  For each method, get the return type
            var returnType = method.getChildren(TYPE).getFirst();

            Type type = TypeUtils.convertType(returnType);
            map.put(methodName, type);
        }
        return map;
    }


    private Map<String, List<Symbol>> buildParams(JmmNode classDecl) {
        Map<String, List<Symbol>> map = new HashMap<>();

        ///  Get each method from the class
        for (var method : classDecl.getChildren(METHOD_DECL)) {
            var methodName = method.get("name");
            List<Symbol> symbols = new ArrayList<>();
            /// Get each method params
            for (var param : method.getChildren(PARAM)) {
                ///  Name of the parameter
                var variableName = param.get("name");
                /// Node with the param info
                var paramType = param.getChildren(TYPE).getFirst();
                /// Type of the parameter
                Type type = TypeUtils.convertType(paramType);

                /// store if type is Vararg
                type.put("isVararg", paramType.get("isVararg"));

                symbols.add(new Symbol(type, variableName));
            }
            map.put(methodName, symbols);
        }
        return map;
    }

    private Map<String, List<Symbol>> buildLocals(JmmNode classDecl) {
        var map = new HashMap<String, List<Symbol>>();

        ///  Get each method from the class
        for (var method : classDecl.getChildren(METHOD_DECL)) {
            var methodName = method.get("name");
            List<Symbol> localVars = new ArrayList<>();
            /// Get each method local variable
            for (var localVar : method.getChildren(VAR_DECL)) {
                ///  Name of the var
                var varName = localVar.get("name");
                /// Node with the var info
                var varType = localVar.getChildren(TYPE).getFirst();
                /// Type of the parameter
                Type type = TypeUtils.convertType(varType);
                localVars.add(new Symbol(type, varName));
            }
            map.put(methodName, localVars);
        }
        return map;
    }

    private List<String> buildMethods(JmmNode classDecl) {
        List<String> methods = new ArrayList<>();

        ///  Get each method
        for (var method : classDecl.getChildren(METHOD_DECL)) {
            /// Get the method name
            var methodName = method.get("name");
            methods.add(methodName);
        }

        return methods;
    }

    private String buildExtendedClass(JmmNode classDecl) {
        /// Get the super class name, if any
        try{
            return classDecl.get("extendedClass");
        } catch (NullPointerException e) {
            return "";
        }
    }

    private List<String> buildImports(JmmNode classDecl) {
        List<String> imports = new ArrayList<>();

        /// Get each import statement
        for (var import_ : classDecl.getChildren(IMPORT_DECL)) {
            /// Get only the last import segment
            var path = import_.get("lastPart");
            imports.add(path);
        }
        return imports;
    }

    private List<Symbol> buildFields(JmmNode classDecl) {
        List<Symbol> fields = new ArrayList<>();

        for (var field : classDecl.getChildren(VAR_DECL)){
            ///  Get name of variable
            String fieldName = field.get("name");

            /// Get node with type info
            var varType = field.getChildren(TYPE).getFirst();
            var type = TypeUtils.convertType(varType);
            fields.add(new Symbol(type, fieldName));
        }

        return fields;
    }

}
