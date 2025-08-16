package pt.up.fe.comp2025.optimization;

import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.analysis.table.Type;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.ast.JmmNodeImpl;
import pt.up.fe.comp2025.ast.TypeUtils;
import pt.up.fe.specs.util.collections.AccumulatorMap;
import pt.up.fe.specs.util.exceptions.NotImplementedException;

import java.util.List;

import static pt.up.fe.comp2025.ast.Kind.TYPE;

/**
 * Utility methods related to the optimization middle-end.
 */
public class OptUtils {


    private final AccumulatorMap<String> temporaries;
    private int ifCounter = 0;
    private int whileCounter = 0;
    private int andCounter = 0;
    private int aux = 0;

    private final TypeUtils types;

    public OptUtils(TypeUtils types) {
        this.types = types;
        this.temporaries = new AccumulatorMap<>();
    }


    public String nextTemp() {

        return nextTemp("tmp");
    }


    public int nextIfId() {
        return ifCounter++;
    }


    public int nextAndId() {
        return andCounter++;
    }


    public int nextWhileId() {
        return whileCounter++;
    }


    public String nextTemp(String prefix) {

        // Subtract 1 because the base is 1
        var nextTempNum = temporaries.add(prefix) - 1;

        return prefix + nextTempNum;
    }


    public String toOllirType(JmmNode typeNode) {
        TYPE.checkOrThrow(typeNode);

        return toOllirType(types.convertType(typeNode));
    }

    public String toOllirType(Type type) {
        if (type.isArray()) {
            return ".array" + toOllirType(type.getName());
        } else {
            return toOllirType(type.getName());
        }
    }

    private String toOllirType(String typeName) {
        // Any other primitive type or class type
        String type = "." + switch (typeName) {
            case "int" -> "i32";
            case "boolean" -> "bool";
            case "String" -> "String";
            default -> typeName;    // In case is a class name
        };

        return type;
    }

    public static JmmNode createNode(String type, String value, String isArray, List<String> hierarchy){
        JmmNode node = new JmmNodeImpl(hierarchy);
        node.put("value",value);
        node.put("type",type);
        node.put("isArray",isArray);
        return node;
    }

    public static boolean isLiteral(JmmNode node) {
        return node.getKind().contains("Literal") || node.getKind().equals("VarRefExpr") || node.getKind().equals("ThisExpr");
    }

    public static boolean isMethodStatic(JmmNode node, SymbolTable table) {
        // The call is being made directly from an imported class. This is only possible if the expr is a VarRef which is not a variable and has same name as an import
        if (!node.getKind().equals("MethodCall")) return false;

        // Get the type of the caller of this method call. If is a variable, then is not calling a static method
        var expr = node.getChild(0);

        if (!expr.getKind().equals("VarRefExpr")) return false; // Means is a series of calls

        Type type = TypeUtils.getType(table, TypeUtils.getMethodName(node), expr.get("value"));
        return type.getName().equals("null");   // If type is null s because is not a variable
    }

}
