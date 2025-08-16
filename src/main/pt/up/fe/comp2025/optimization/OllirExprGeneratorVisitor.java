package pt.up.fe.comp2025.optimization;

import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.analysis.table.Type;
import pt.up.fe.comp.jmm.ast.AJmmVisitor;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.ast.PreorderJmmVisitor;
import pt.up.fe.comp2025.ast.TypeUtils;

import static pt.up.fe.comp2025.ast.Kind.*;

/**
 * Generates OLLIR code from JmmNodes that are expressions.
 */
public class OllirExprGeneratorVisitor extends AJmmVisitor<Void, OllirExprResult> {

    private static final String SPACE = " ";
    private static final String ASSIGN = ":=";
    private final String END_STMT = ";\n";

    private final SymbolTable table;

    private final TypeUtils types;
    private final OptUtils ollirTypes;


    public OllirExprGeneratorVisitor(SymbolTable table, OptUtils ollirTypes) {
        this.table = table;
        this.types = new TypeUtils(table);
        this.ollirTypes = ollirTypes;
    }


    @Override
    protected void buildVisitor() {
        addVisit(VAR_REF_EXPR, this::visitVarRef);
        addVisit(INTEGER_LITERAL, this::visitInteger);
        addVisit(BOOLEAN_LITERAL, this::visitBooleanLiteral);
        addVisit(THIS_EXPR, this::visitThisExpr);
        addVisit(PARENTHESIS, this::visitParenthesis);
        addVisit(NEGATION, this::visitNegation);
        addVisit(METHOD_CALL, this::visitMethodCall);
        addVisit(BINARY_EXPR, this::visitBinaryExpr);
        addVisit(BINARY_EXPR_BOOL, this::visitBinaryExpr);
        addVisit(BOOLEAN_EXPR, this::visitBooleanExpr);
        addVisit(ARRAY_INDEX, this::visitArrayIndex);
        addVisit(LENGTH, this::visitLength);
        addVisit(DECLARE_ARRAY, this::visitDeclareArray);
        addVisit(DECLARE_OBJECT, this::visitDeclareObject);
        addVisit(ARRAY_VALUES, this::visitArrayValues);

        setDefaultVisit(this::defaultVisit);
    }


    private OllirExprResult visitVarRef(JmmNode node, Void unused) {
        // If the variable is not local, we must use getfield()
        var id = node.get("value");

        var correctID = id;
        if (id.startsWith("$")) correctID = "\"" + id + "\"";

        // If the varRef is being used in a methodCall of an imported static method, we only return the import class name
        if (node.getParent().getKind().equals("MethodCall") && TypeUtils.getType(table, TypeUtils.getMethodName(node), id).getName().equals("null") && node.getIndexOfSelf() == node.getParent().getChild(0).getIndexOfSelf()) {
            return new OllirExprResult(correctID);
        }

        Type type = types.getExprType(node);
        String ollirType = ollirTypes.toOllirType(type);

        StringBuilder computation = new StringBuilder();
        boolean isField = TypeUtils.isField(table, id, TypeUtils.getMethodName(node), node);
        String nextTemp = "";
        if (isField){
            // <temp>.<type> :=.<type> getfield(this, <id>.<type>).<type>;
            nextTemp = ollirTypes.nextTemp();
            computation.append(nextTemp).append(ollirType).append(SPACE).append(ASSIGN).append(ollirType)
                    .append(SPACE).append("getfield(this, ").append(correctID).append(ollirType).append(")").append(ollirType).append(END_STMT);
        }

        String code = isField ? nextTemp + ollirType: correctID + ollirType;

        return new OllirExprResult(code, computation.toString());
    }


    private OllirExprResult visitInteger(JmmNode node, Void unused) {
        var intType = TypeUtils.newIntType();
        String ollirIntType = ollirTypes.toOllirType(intType);
        String code = node.get("value") + ollirIntType;
        return new OllirExprResult(code);
    }


    private OllirExprResult visitBooleanLiteral(JmmNode node, Void unused) {
        // False = 0 and True = 1
        var boolType = new Type("boolean", false);
        String ollirIntType = ollirTypes.toOllirType(boolType);
        String code = (node.get("value").equals("true") ? "1" : "0") + ollirIntType;
        return new OllirExprResult(code);
    }


    private OllirExprResult visitThisExpr(JmmNode node, Void unused) {
        var thisType = new Type(this.table.getClassName(), false);
        String ollirIntType = ollirTypes.toOllirType(thisType);
        String code = node.get("value") + ollirIntType;
        return new OllirExprResult(code);
    }


    private OllirExprResult visitParenthesis(JmmNode node, Void unused) {
        return visit(node.getChild(0));
    }


    private OllirExprResult visitNegation(JmmNode node, Void unused) {
        JmmNode expr = node.getChild(0);
        var result = visit(expr);

        // After the computation, append the temp variable that will store the result
        Type type = new Type("boolean", false);
        String ollirType = ollirTypes.toOllirType(type);
        String code = ollirTypes.nextTemp() + ollirType;

        // The computation is available at result.getComputation(), the variable where that computation was stores is
        // available at result.getCode() and the result of the negation itself will be stored in "code"

        String computation = result.getComputation() +  // Add the computation associated with the negation
                             code + SPACE + ASSIGN + ollirType + SPACE + "!" + ollirType + SPACE + result.getCode() + END_STMT; // Store the negation result in a temp var

        return new OllirExprResult(code, computation);
    }

    /**
     * Only if the parent of a MethodCall node is Expression, the return values does not need to be stored
     * This is the only node that needs to consider this, because others nodes are not allowed to be a standalone expression
     */
    private OllirExprResult visitMethodCall(JmmNode node, Void unused) {
        // invokevirtual(<object>, <methodName>, <...call args>).<type>;
        // Get the computation and code of the object being accessed
        var objectResult = visit(node.getChild(0));

        // Get the computation and code for all call args
        StringBuilder callArgs = new StringBuilder();
        StringBuilder computation = new StringBuilder(objectResult.getComputation());
        for (int i = 1; i < node.getNumChildren(); i++){
            var result = visit(node.getChild(i));
            callArgs.append(", ").append(result.getCode());
            computation.append(result.getComputation());
        }

        String methodName = node.get("name");
        String methodType = ollirTypes.toOllirType(types.getExprType(node));

        // If type is "super" or "imported", means it is not being stored, so is void, aka, ".V"
        methodType = (methodType.equals(".super") || methodType.equals(".imported") || methodType.equals(".void")) ? ".V" : methodType;

        String code = "";
        // If the parent node is not an Expression, store the result in a secondary variable
        if (!node.getParent().getKind().equals("Expression")){
            // Store the result of calling it and complete the computation to also save that is being stored
            String nextTemp = ollirTypes.nextTemp();
            code = nextTemp + methodType;
            computation.append(code).append(SPACE).append(ASSIGN).append(methodType).append(SPACE);
        }

        // Add everything together, all secondary computations and call args code. If is a static method, invokestatic, otherwise invokevirtual
        if (OptUtils.isMethodStatic(node, table)){
            computation.append("invokestatic(").append(objectResult.getCode()).append(", \"").append(methodName).append("\"")
                    .append(callArgs).append(")").append(methodType).append(END_STMT);
        } else{
            computation.append("invokevirtual(").append(objectResult.getCode()).append(", \"").append(methodName).append("\"")
                    .append(callArgs).append(")").append(methodType).append(END_STMT);
        }
        return new OllirExprResult(code, computation.toString());

    }


    private OllirExprResult visitArrayIndex(JmmNode node, Void unused) {
        // Left child might need computation (can be, for instance a method call that returns an array)
        var lhs = visit(node.getChild(0));

        // Right child might not be a literal, but a method call or operation that returns an integer
        var rhs = visit(node.getChild(1));

        // Append all the aux computations and store the result into a temp var
        StringBuilder computation = new StringBuilder();
        computation.append(lhs.getComputation())
                .append(rhs.getComputation());

        // Build store the result in a temp var (<tempVar>.<type> :=.<type> <var with array>[<var with index>].<type>)
        String nextTemp = ollirTypes.nextTemp();
        String valueType = ollirTypes.toOllirType(types.getExprType(node));
        computation.append(nextTemp).append(valueType).append(SPACE).append(ASSIGN).append(valueType).append(SPACE)
                .append(lhs.getCode()).append("[").append(rhs.getCode()).append("]").append(valueType).append(END_STMT);

        return new OllirExprResult(nextTemp + valueType, computation.toString());
    }


    private OllirExprResult visitLength(JmmNode node, Void unused) {
        // Only need to visit the child, add the child computation and store the length result in a temp var
        // <temp>.<type/int> :=.<type> arraylength(<var with array>).<type>;
        var result = visit(node.getChild(0));
        String type = ollirTypes.toOllirType(new Type("int", false));
        String nextTemp = ollirTypes.nextTemp();
        String computation = result.getComputation() +
                nextTemp + type + SPACE + ASSIGN + type + " arraylength(" + result.getCode() + ")" + type + END_STMT;

        return new OllirExprResult(nextTemp + type, computation);
    }


    private OllirExprResult visitDeclareArray(JmmNode node, Void unused) {
        // Get the array size, might be a literal or depend on input
        var result = visit(node.getChild(0));

        // Allocate the array
        String arrayTemp = ollirTypes.nextTemp();
        String arrayType = ollirTypes.toOllirType(types.getExprType(node));
        String arrayCode = arrayTemp + arrayType;
        String intType = ollirTypes.toOllirType(new Type("int", false));

        StringBuilder computation = new StringBuilder();
        // Append the auxiliary steps for get array size
        computation.append(result.getComputation());

        // Allocate the array
        computation.append(allocateArray(arrayTemp, arrayType, intType, result.getCode()));

        return new OllirExprResult(arrayCode, computation.toString());
    }


    private OllirExprResult visitDeclareObject(JmmNode node, Void unused) {
        // Needs to store the creation in a temp var and then invoke the constructor
        // Because it already stores in a secondary variable, no need to check if we need to store or not, like it was done in the methodCall
        String className = node.get("name");
        String objectType = ollirTypes.toOllirType(new Type(className, false));

        // Create the variable (<temp>.<type> :=.<type> new(<type>).<type>;)
        String nextTemp = ollirTypes.nextTemp();
        StringBuilder computation = new StringBuilder();
        computation.append(nextTemp).append(objectType).append(SPACE).append(ASSIGN).append(objectType).append(SPACE)
                .append("new(").append(className).append(")").append(objectType).append(END_STMT);

        // Call the constructor for that variable (invokespecial(<temp with the var>.<type>, "<init>").V;)
        computation.append("invokespecial(").append(nextTemp).append(objectType).append(", \"<init>\").V").append(END_STMT);

        return new OllirExprResult(nextTemp + objectType, computation.toString());
    }


    private OllirExprResult visitArrayValues(JmmNode node, Void unused) {
        int arraySize = node.getNumChildren();
        String arrayTemp = ollirTypes.nextTemp();

        String arrayType = ollirTypes.toOllirType(types.getExprType(node));
        String intType = ollirTypes.toOllirType(new Type("int", false));
        String arrayValuesType = arraySize > 0 ? ollirTypes.toOllirType(types.getExprType(node.getChild(0))) : "";

        StringBuilder computation = new StringBuilder();
        // Allocate the array
        computation.append(allocateArray(arrayTemp, arrayType, intType, arraySize));

        // For each child, append the computation and store the result in the correct index in the new array (array stored in nextTemp)
        for (var index = 0; index < arraySize; index++) {
            var result = visit(node.getChild(index));
            computation.append(result.getComputation());

            // Add the temp var (in case of a literal, works the same) to the correct index (<nextTemp>[<index>.i32].i32 :=.i32 <literal or var created>.i32;)
            computation.append(arrayTemp).append("[").append(index).append(intType).append("]").append(arrayValuesType)
                    .append(SPACE).append(ASSIGN).append(arrayValuesType).append(SPACE).append(result.getCode()).append(END_STMT);
        }

        return new OllirExprResult(arrayTemp + arrayType, computation.toString());
    }


    private OllirExprResult visitBinaryExpr(JmmNode node, Void unused) {

        var lhs = visit(node.getChild(0));
        var rhs = visit(node.getChild(1));

        StringBuilder computation = new StringBuilder();

        // code to compute the children
        computation.append(lhs.getComputation());
        computation.append(rhs.getComputation());

        // code to compute self
        Type resType = types.getExprType(node); // Type of the expression and operands, of course
        String resOllirType = ollirTypes.toOllirType(resType);

        if (node.getParent().getKind().equals(ASSIGN_STMT.toString())) {  // Don't store result in a tmp variable, feed it to assign
            Type type = types.getExprType(node);
            String code = lhs.getCode() + SPACE +
                    node.get("op") + ollirTypes.toOllirType(type) + SPACE +
                    rhs.getCode();

            return new OllirExprResult(code, computation);
        } else {    // Store the result
            String code = ollirTypes.nextTemp() + resOllirType; // Aux var that will hold the intermediary calculation

            // We append to the computation the assigment itself. the computation might be empty, which affects nothing
            computation.append(code).append(SPACE)
                    .append(ASSIGN).append(resOllirType).append(SPACE)
                    .append(lhs.getCode()).append(SPACE);

            // Build, if any, the auxiliary rhs
            Type type = types.getExprType(node);
            computation.append(node.get("op")).append(ollirTypes.toOllirType(type)).append(SPACE)
                    .append(rhs.getCode()).append(END_STMT);

            return new OllirExprResult(code, computation);
        }
    }

    /**
     * This visit will check if the lhs is true or false. If false, sets the result to 0 (false) and jumps to the end,
     * otherwise sets the result to the value of the rhs. This is because the Javamm only accepts '&&'. In case of '||',
     * would be the same, except it would not evaluate the rhs if the lhs was true.
     */
    private OllirExprResult visitBooleanExpr(JmmNode node, Void unused) {
        var lhs = visit(node.getChild(0));

        StringBuilder computation = new StringBuilder();
        // Append lhs computation
        computation.append(lhs.getComputation());

        // To do the Short-circuit evaluation, we must evaluate the lhs. If true we continue checking, otherwise we jump to the end
        int nextIf = this.ollirTypes.nextIfId();
        computation.append("if(").append(lhs.getCode()).append(") goto then").append(nextIf).append(END_STMT);

        // If the condition is false, then the hole value is false and just to the end (no need to see the rhs)
        String andTemp = String.format("andTmp%d", this.ollirTypes.nextAndId());
        String type = ollirTypes.toOllirType(types.getExprType(node.getChild(0)));
        computation.append(andTemp).append(type).append(SPACE).append(ASSIGN).append(type).append(SPACE).append("0").append(type).append(END_STMT)  // andTmp0.bool :=.bool 0.bool;
                   .append("goto ").append("endif").append(nextIf).append(END_STMT);    // goto endif0;

        var rhs = visit(node.getChild(1));
        // This is the then part. Must check the right expression to evaluate the expression. getting here means that the expression was true && '?'. So the '?' will determine the result
        computation.append("then").append(nextIf).append(":\n")
                .append(rhs.getComputation())
                .append(andTemp).append(type).append(SPACE).append(ASSIGN).append(type).append(SPACE).append(rhs.getCode()).append(END_STMT)
                .append("endif").append(nextIf).append(":\n");

        return new OllirExprResult(andTemp + type, computation.toString());
    }

    private String allocateArray(String varTemp, String arrayType, String intType, int arraySize) {
        // Allocate the array (temp.array.<type> :=.array.<type> new(array, <size>.<type>).array.<type>)
        return varTemp + arrayType +
                SPACE + ASSIGN + arrayType + SPACE + "new(array, " + arraySize +
                intType + ")" + arrayType + END_STMT;
    }

    private String allocateArray(String varTemp, String arrayType, String intType, String arraySize) {
        // Allocate the array (temp.array.<type> :=.array.<type> new(array, <size>.<type>).array.<type>)
        return varTemp + arrayType +
                SPACE + ASSIGN + arrayType + SPACE + "new(array, " + arraySize + ")" + arrayType + END_STMT;
    }

    /**
     * Default visitor. Visits every child node and return an empty result.
     *
     * @param node
     * @param unused
     * @return
     */
    private OllirExprResult defaultVisit(JmmNode node, Void unused) {

        for (var child : node.getChildren()) {
            visit(child);
        }

        return OllirExprResult.EMPTY;
    }

}
