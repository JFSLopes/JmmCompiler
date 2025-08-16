package pt.up.fe.comp2025.transform;

import pt.up.fe.comp.jmm.analysis.table.Symbol;
import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.ast.JmmNodeImpl;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class NormalizerUtils {

    public static void varargToArray(JmmNode type){
        Map<String, String> attributes = new HashMap<>();
        attributes.put("name", type.get("name"));
        attributes.put("isArray", "true");
        attributes.put("isVararg", "true");

        List<String> hierarchy = new ArrayList<>();
        hierarchy.add("Type");

        type.replace(NormalizerUtils.createNode(attributes, hierarchy));
    }

    /**
     * This method assumes that "methodCall" is calling a method with vararg
     * The call is always valid, as it was previous tested
     * If vararg param is receiving:
     *      -> Empty => Update to an empty list
     *      -> An array => No need to do anything as it already receiving a list
     *      -> A sequence of elements => Build an array with them
     */
    public static void callWithVarargsToArray(JmmNode methodCall, SymbolTable table){
        // Method must belong to the main class
        if (!methodCall.get("type").equals(table.getClassName())){
            return;
        }

        // Check if the call is for the main class and not the super or extended
        if (!table.getMethods().contains(methodCall.get("name"))) {
            return;
        }

        // Check if method as a vararg
        List<Symbol> params = table.getParameters(methodCall.get("name"));
        if (!params.isEmpty() && params.getLast().getType().get("isVararg").equals("false")) {
            return;
        }

        // Retrieve the call args
        List<JmmNode> children = methodCall.getChildren();
        List<JmmNode> callArgs = new ArrayList<>();
        for (int i = 1; i < children.size(); i++) {   // Skip the first expr, is the variable name
            callArgs.add(children.get(i));
        }

        // If the number of callArgs is equal to the number of parameters, check if it's receiving a list. If it is, do nothing
        if (callArgs.size() == params.size()) {
            if (callArgs.getLast().getKind().equals("ArrayValues")) return;
        }

        Map<String, String> attributes = new HashMap<>();
        attributes.put("isArray", "true");

        List<String> hierarchy = new ArrayList<>();
        hierarchy.add("ArrayValues");
        hierarchy.add("Expr");

        // If the number of callArgs is less than the number of parameters, the vararg is empty.
        if (callArgs.size() < params.size()) {
            attributes.put("type", "any");
            JmmNode newChild = NormalizerUtils.createNode(attributes, hierarchy);

            // Add the empty list to the call args
            methodCall.add(newChild);

        } else { // Must transform the sequence of values into an array and remove them from the initial node
            // New ArrayValues node. The type is the same as the param
            attributes.put("type", params.getLast().getType().getName());
            JmmNode arrayValues = NormalizerUtils.createNode(attributes, hierarchy);

            int startIndex = params.size() - 1;
            for (int i = startIndex; i < callArgs.size(); i++) {
                arrayValues.add(callArgs.get(i));
                methodCall.removeChild(callArgs.get(i));
            }

            // Add the list
            methodCall.add(arrayValues);
        }
    }


    public static JmmNode createNode(Map<String, String> nodeAttributes, List<String> hierarchy){
        JmmNode node = new JmmNodeImpl(hierarchy);

        for (Map.Entry<String, String> entry : nodeAttributes.entrySet()) {
            node.put(entry.getKey(), entry.getValue());
        }

        return node;
    }

}
