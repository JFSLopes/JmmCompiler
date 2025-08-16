package pt.up.fe.comp2025.optimization;

import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.analysis.table.Type;
import pt.up.fe.comp.jmm.ast.AJmmVisitor;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.ast.JmmNodeImpl;
import pt.up.fe.comp2025.ast.TypeUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.stream.Collectors;

import static pt.up.fe.comp2025.ast.Kind.*;

/**
 * Generates OLLIR code from JmmNodes that are not expressions.
 */
public class OllirGeneratorVisitor extends AJmmVisitor<Void, String> {

    private static final String SPACE = " ";
    private static final String ASSIGN = ":=";
    private final String END_STMT = ";\n";
    private final String NL = "\n";
    private final String L_BRACKET = " {\n";
    private final String R_BRACKET = "}\n";


    private final SymbolTable table;

    private final TypeUtils types;
    private final OptUtils ollirTypes;


    private final OllirExprGeneratorVisitor exprVisitor;

    public OllirGeneratorVisitor(SymbolTable table) {
        this.table = table;
        this.types = new TypeUtils(table);
        this.ollirTypes = new OptUtils(types);
        exprVisitor = new OllirExprGeneratorVisitor(table, this.ollirTypes);
    }


    @Override
    protected void buildVisitor() {
        setDefaultVisit(this::defaultVisit);

        addVisit(PROGRAM, this::visitProgram);
        addVisit(IMPORT_DECL, this::visitImportDecl);
        addVisit(CLASS_DECL, this::visitClass);
        addVisit(METHOD, this::visitMethodDecl);
        addVisit(MAIN, this::visitMethodDecl);
        addVisit(RETURN_STMT, this::visitReturnStmt);
        addVisit(PARAM, this::visitParam);
        addVisit(VAR_DECL, this::visitVarDecl);
        addVisit(BLOCK_STMT, this::visitBlockStmt);
        addVisit(IF_STMT, this::visitIfStmt);
        addVisit(WHILE_EXPR, this::visitWhileExpr);
        addVisit(EXPRESSION, this::visitExpression);
        addVisit(ASSIGN_STMT, this::visitAssignStmt);
        addVisit(ASSIGN_STMT_ARRAY, this::visitAssignStmtArray);
    }


    private String visitProgram(JmmNode node, Void unused) {
        StringBuilder code = new StringBuilder();

        // Visit the imports
        for (var child : node.getChildren(IMPORT_DECL)) {
            code.append(visit(child));
        }
        code.append(NL);

        // Visit the class
        code.append(visit(node.getChildren().getLast()));

        return code.toString();
    }


    private String visitImportDecl(JmmNode node, Void unused) {
        String raw = node.get("name"); // e.g., "[a, aa, A]"

        // Remove brackets and split by ", "
        String[] parts = raw.substring(1, raw.length() - 1).split(",\\s*");

        // Join with dots
        return "import " + String.join(".", parts) + END_STMT;
    }


    private String visitClass(JmmNode node, Void unused) {
        StringBuilder code = new StringBuilder();

        // Build class block
        code.append(table.getClassName());
        // If extended, add (extends <Class name>)
        if (node.hasAttribute("extendedClass")) code.append(SPACE).append("extends ").append(node.get("extendedClass"));
        code.append(L_BRACKET);
        code.append(NL);


        // Build the fields
        for (var child : node.getChildren(VAR_DECL)) {
            code.append(visit(child));
        }

        // Build the constructor
        code.append(NL);
        code.append(buildConstructor());
        code.append(NL);

        // Build the methods
        for (var child : node.getChildren(METHOD_DECL)) {
            var result = visit(child);
            code.append(result);
        }

        code.append(R_BRACKET);
        return code.toString();
    }


    private String visitMethodDecl(JmmNode node, Void unused) {
        StringBuilder code = new StringBuilder(".method ");

        // Check if is public
        if (node.getBoolean("isPublic", false)) code.append("public ");

        // If has varargs, append "varargs"
        if (!node.getChildren(PARAM).isEmpty() && node.getChildren(PARAM).getLast().getChild(0).get("isVararg").equals("true")) {
            System.out.println("NODE: " + node.getChildren(PARAM).getLast().getChild(0).getAttributes());
            code.append("varargs ");
        }

        // Check if is static
        if (node.getBoolean("isStatic", false)) code.append("static ");

        // Build method name
        if (node.get("name").equals("varargs")) code.append("\"varargs\"");
        else code.append(node.get("name"));

        // Build method params
        code.append("(");
        var children = node.getChildren(PARAM);
        for (int i = 0; i < children.size(); i++) {
            code.append(visit(children.get(i)));
            if (i < children.size() - 1) code.append(", ");
        }
        code.append(")");

        // Build the return type
        String returnType = this.ollirTypes.toOllirType(node.getChild(0));
        // If is void, append .V
        returnType = returnType.equals(".void") ? ".V" : returnType;
        code.append(returnType);
        code.append(L_BRACKET);

        // Build the statements
        for (var child : node.getChildren(STMT)) {
            code.append(visit(child));
        }

        // Build the return stmt
        if (returnType.equals(".V")) {
            code.append("ret.V").append(END_STMT);
        } else {
            code.append(visit(node.getChildren().getLast()));
        }

        // Close the method
        code.append(R_BRACKET);
        code.append(NL);

        return code.toString();
    }


    private String visitReturnStmt(JmmNode node, Void unused) {
        StringBuilder code = new StringBuilder();
        var result = exprVisitor.visit(node.getChild(0));

        Type returnType = this.getReturnType(node);

        // Append any extra computation
        code.append(result.getComputation());

        // Append the return statement (ret.<type> <temp var>;)
        code.append("ret").append(ollirTypes.toOllirType(returnType)).append(SPACE)
                .append(result.getCode()).append(END_STMT);

        return code.toString();
    }


    private String visitParam(JmmNode node, Void unused) {

        var typeCode = ollirTypes.toOllirType(node.getChild(0));
        var id = node.get("name");

        String code = id + typeCode;

        return code;
    }


    private String visitVarDecl(JmmNode node, Void unused) {
        return ".field" +
                SPACE +
                "public" +
                SPACE +
                node.get("name") +
                this.ollirTypes.toOllirType(node.getChild(0)) +
                ";" +
                NL;
    }


    private String visitBlockStmt(JmmNode node, Void unused) {
        // Visit all children and add their code together
        StringBuilder code = new StringBuilder();
        for (var child : node.getChildren(STMT)){
            code.append(visit(child));
        }
        return code.toString();
    }


    private String visitIfStmt(JmmNode node, Void unused) {
        /*
         * The idea to transform this into OLLIR is:
         *      -> For each IF, jump to a "then"
         *      -> Bellow the IF, place all the ELSE code and in the end of the code place a jump to a "ENDIF"
         *      -> The IF code will be between the "THEN" and "ENDIF"
         * So the code will look like:
         *      if (condition) goto then0;
         *      <else code>;
         *      goto endif0;
         *      then0: <if code>
         *      endif;
         */
        // Get the condition computation
        var condResult = exprVisitor.visit(node.getChild(0));

        StringBuilder code = new StringBuilder();
        // Build the condition
        int nextID = ollirTypes.nextIfId();
        code.append(condResult.getComputation());   // Add the extra computation
        code.append("if (").append(condResult.getCode()).append(") goto then").append(nextID).append(END_STMT); // if (condition) goto then0;

        // Build the else block -> <else code>;
        code.append(visit(node.getChild(2)));

        // Build the goto -> goto endif0;
        code.append("goto endif").append(nextID).append(END_STMT);

        // Build the if block -> then0: <if code>
        code.append("then").append(nextID).append(":").append(NL);
        code.append(visit(node.getChild(1)));

        // Build the endif -> endif0;
        code.append("endif").append(nextID).append(":").append(NL);

        return code.toString();
    }


    private String visitWhileExpr(JmmNode node, Void unused) {
        /*
         * The idea to transform this into OLLIR is:
         *      -> Create a loop section
         *      -> Check for the exit condition
         *      -> Execute the while code if the condition is true
         * So the code will look like:
         *      while0: # loop section
         *      if (!<condition>) goto endif0;
         *      < while code>
         *      goto while0;
         *      endif0:
         */
        StringBuilder code = new StringBuilder();
        // Create the loop section (while0:)
        int nextLoopID = ollirTypes.nextWhileId();
        code.append("while").append(nextLoopID).append(":").append(NL);

        // Create the condition section (if (!<condition>) goto endif0;)
        int nextIfID = ollirTypes.nextIfId();
        var conditionResult = exprVisitor.visit(node.getChild(0));
        code.append(conditionResult.getComputation());
        code.append("if (!.bool ").append(conditionResult.getCode()).append(") goto endif").append(nextIfID).append(END_STMT);

        // Add the while code (< while code>)
        code.append(visit(node.getChild(1)));

        // Add the jump back to the loop beginning (goto while0;)
        code.append("goto while").append(nextLoopID).append(END_STMT);

        // Add the endif (endif0:)
        code.append("endif").append(nextIfID).append(":").append(NL);

        return code.toString();
    }


    private String visitExpression(JmmNode node, Void unused) {
        // Only uses the getComputation as the values are not saved
        return exprVisitor.visit(node.getChild(0)).getComputation();
    }


    private String visitAssignStmt(JmmNode node, Void unused) {
        // Get the computation for the expr
        var exprResult = exprVisitor.visit(node.getChild(0));

        StringBuilder code = new StringBuilder();

        // Add the computation
        code.append(exprResult.getComputation());

        // Store the result
        String varName = node.get("name");
        String correctVarName = varName;
        if (varName.startsWith("$")) correctVarName = "\"" + varName + "\"";

        String methodName = TypeUtils.getMethodName(node);  // Need because of scope precedence
        String varType = ollirTypes.toOllirType(TypeUtils.getType(table, methodName, varName));
        if (TypeUtils.isField(table, varName, TypeUtils.getMethodName(node), null)){ // If is a field (putfield(this, <varName>.<varType>, <temp var>).V;)
            code.append("putfield(this, ").append(correctVarName).append(varType).append(", ").append(exprResult.getCode()).append(").V").append(END_STMT);
        } else { // If is not a field (<varName>.<type> :=.<type> <temp var>;)
            code.append(correctVarName).append(varType).append(SPACE).append(ASSIGN).append(varType).append(SPACE).append(exprResult.getCode()).append(END_STMT);
        }

        return code.toString();
    }


    private String visitAssignStmtArray(JmmNode node, Void unused) {
        // Get the extra computation
        var indexResult = exprVisitor.visit(node.getChild(0));
        var valueResult = exprVisitor.visit(node.getChild(1));

        StringBuilder code = new StringBuilder();

        // Append extra computation
        code.append(indexResult.getComputation());
        code.append(valueResult.getComputation());

        // Info needed to create the node
        String varName = node.get("name");
        String methodName = TypeUtils.getMethodName(node);  // Need because of scope precedence
        Type newNodeType = TypeUtils.getType(table, methodName, varName);
        String valueType = ollirTypes.toOllirType(types.getExprType(node.getChild(1)));

        // Create a VarRefNode from the var name, to make use of exprVisitor and not mess up the nextTemp counter
        JmmNode newNode = new JmmNodeImpl(new ArrayList<>(Arrays.asList("VarRefExpr","Expr")));
        newNode.put("value", varName);
        newNode.put("type", newNodeType.getName());
        newNode.put("isArray", newNodeType.isArray() ? "true" : "false");
        newNode.setParent(node.getParent());

        // Store the value
        var varResult = exprVisitor.visit(newNode);
        code.append(varResult.getComputation());
        if (TypeUtils.isField(table, varName, TypeUtils.getMethodName(node), null)){ // If is a field (<temp var with array>[<index>.i32].<value type> :=.<value type> <value location>;)
            code.append(varResult.getCode()).append("[").append(indexResult.getCode()).append("]").append(valueType).append(SPACE).append(ASSIGN).append(valueType)
                    .append(SPACE).append(valueResult.getCode()).append(END_STMT);
        } else { // If is not a field (<varName>[<index>.i32].<value type> :=.<value type> <value location>;)
            code.append(varName).append("[").append(indexResult.getCode()).append("]").append(valueType).append(SPACE).append(ASSIGN).append(valueType)
                    .append(SPACE).append(valueResult.getCode()).append(END_STMT);
        }

        return code.toString();
    }


    private String buildConstructor() {

        return """
                .construct %s().V {
                    invokespecial(this, "<init>").V;
                }
                """.formatted(table.getClassName());
    }

    /**
     * Default visitor. Visits every child node and return an empty string.
     *
     * @param node
     * @param unused
     * @return
     */
    private String defaultVisit(JmmNode node, Void unused) {

        for (var child : node.getChildren()) {
            visit(child);
        }

        return "";
    }

    private Type getReturnType(JmmNode node) {
        while (node != null) {
            if (node.getKind().equals("Method") || node.getKind().equals("Main")) {
                JmmNode type = node.getChild(0);
                return new Type(type.get("name"), type.get("isArray").equals("true"));
            }
            node = node.getParent();
        }
        return null;
    }
}
