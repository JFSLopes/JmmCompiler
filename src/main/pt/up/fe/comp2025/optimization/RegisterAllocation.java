package pt.up.fe.comp2025.optimization;

import org.specs.comp.ollir.*;
import org.specs.comp.ollir.inst.*;
import org.specs.comp.ollir.type.ClassKind;
import org.specs.comp.ollir.type.ClassType;
import pt.up.fe.comp.jmm.ollir.OllirResult;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp.jmm.report.Stage;

import java.lang.reflect.Parameter;
import java.util.*;

public class RegisterAllocation {

    private int n;
    private ClassUnit classUnit;
    private List<Report> reports;
    private int minK;

    public RegisterAllocation(OllirResult ollirResult, int n) {
        this.n = n ;
        this.classUnit = ollirResult.getOllirClass();
        this.reports = ollirResult.getReports();

        allocateRegisters();
    }

    public void allocateRegisters() {
        this.classUnit.buildCFGs();
        boolean error = false;
        for (Method method : classUnit.getMethods()) {

            // Liveness Analysis
            Map<Instruction, Set<String>> liveIn = new HashMap<>();
            Map<Instruction, Set<String>> liveOut = new HashMap<>();
            Map<Instruction, Set<String>> def = new HashMap<>();
            Map<Instruction, Set<String>> use = new HashMap<>();

            livenessAnalysis(method, liveIn, liveOut, def, use);

            // Inference Graph
            Map<String, Set<String>> interferenceGraph = buildInterferenceGraph(method, def, liveOut);
            //System.out.println("Interference graph: " + interferenceGraph);

            // Graph Coloring
            int reservedRegisters = method.getParams().size();
            if (!method.isStaticMethod()) reservedRegisters++;
            Map<String, Integer> coloring = colorGraph(interferenceGraph, reservedRegisters, method);
            System.out.println("Coloring: " + coloring);
            if (coloring == null || error) {
                int temp = n;
                n = 0;
                coloring = colorGraph(interferenceGraph, reservedRegisters, method);
                n = temp;
                error = true;
            }
            // Update Registers
            for (var entry : coloring.entrySet()) {
                String operand = entry.getKey();
                int newRegister = entry.getValue();

                Descriptor descriptor = method.getVarTable().get(operand);
                if (descriptor != null) {
                    descriptor.setVirtualReg(newRegister);
                }

                // Report Mapping
                this.reports.add(Report.newLog(
                        Stage.OPTIMIZATION,
                        -1,
                        -1,
                        "Variable '" + operand + "' mapped to JVM register " + newRegister + " (Method: " + method.getMethodName() + ")",
                        null
                ));
            }
            System.out.println(method.getMethodName() + ": " + method.getVarTable());
        }

        System.out.println("Number of registers: " + minK);

        // Report Error
        if (error) {
            this.reports.add(Report.newError(
                    Stage.OPTIMIZATION,
                    -1,
                    -1,
                    "Register allocation failed: need at least " + this.minK + " registers (excluding reserved).",
                    null
            ));
        }
    }

    private void livenessAnalysis(Method method, Map<Instruction, Set<String>> in, Map<Instruction, Set<String>> out, Map<Instruction, Set<String>> def, Map<Instruction, Set<String>> use) {

        List<Instruction> instructions = method.getInstructions();

        // Set parameter IDs (Used in the getUse)
        for (int i = 0; i < method.getParams().size(); i++) {
            Operand op = (Operand) method.getParams().get(i);
            op.setParamId(i);
        }

        // Initialize in, out, def, use sets
        for (Instruction inst : instructions) {
            in.put(inst, new HashSet<>());
            out.put(inst, new HashSet<>());
            def.put(inst, getDef(inst, method.getVarTable()));
            use.put(inst, getUse(inst, method));
        }

        boolean change;
        do {
            change = false;
            for (Instruction inst : instructions) {
                Set<String> liveIn = in.get(inst);
                Set<String> liveOut = out.get(inst);

                Set<String> defVar = def.get(inst);
                Set<String> useVar = use.get(inst);

                Set<String> liveInPrime = new HashSet<>(liveIn);
                Set<String> liveOutPrime = new HashSet<>(liveOut);

                // Compute new in set: use ∪ (out - def)
                liveIn.clear();
                liveIn.addAll(liveOut);
                liveIn.removeAll(defVar);
                liveIn.addAll(useVar);

                // Compute new out set: ∪ in[succ] for all successors
                for (Node successorNode : inst.getSuccessors()) {
                    if (successorNode instanceof Instruction successor) {
                        liveOut.addAll(in.get(successor));
                    }
                }

                // Check if anything changed
                if (!liveIn.equals(liveInPrime) || !liveOut.equals(liveOutPrime)) {
                    change = true;
                }
            }
        } while (change);
    }

    // Find Instruction's Def set - Write to a variable (e.g., instruction a = 0 will have 'a' in its def set)
    private Set<String> getDef(Instruction inst, HashMap<String, Descriptor> varTable) {
        Set<String> defSet = new HashSet<>();
        if (inst.getInstType() == InstructionType.ASSIGN) {
            AssignInstruction assign  = (AssignInstruction) inst;
            Element dest = assign.getDest();

            Descriptor descriptor = varTable.get(((Operand) dest).getName());
            // Check if is variable
            if (!dest.isLiteral() && descriptor.getScope() != VarScope.FIELD && descriptor.getScope() != VarScope.PARAMETER) {
                defSet.add(((Operand) dest).getName());
            }
        }
        return defSet;
    }

    // Find Instruction's Use set - Read of a variable (e.g., instruction a = b + c will have 'b' and 'c' in its use set)
    private Set<String> getUse(Instruction inst, Method method) {
        Set<String> useSet = new HashSet<>();
        switch (inst.getInstType()) {
            case ASSIGN -> {
                AssignInstruction assign = (AssignInstruction) inst;
                useSet.addAll(getUse(assign.getRhs(), method));
            }
            case CALL -> {
                CallInstruction call = (CallInstruction) inst;

                String kind = call.getInvocationKind(); // Only checks if is a method call that might use variables (new does not use variables -> initialize an array)
                if (!kind.equals("InvokeStatic") && !kind.equals("InvokeVirtual") && !kind.equals("InvokeSpecial")) {
                    break;
                }

                if (call.getCaller() instanceof Operand operand && !operand.isLiteral() && !ClassType.is(operand.getType(), ClassKind.CLASS) && !ClassType.is(operand.getType(), ClassKind.THIS)) {
                    if (!this.isParamOrLiteral(call.getCaller(), method)) {
                        useSet.add(operand.getName());
                    }
                }
                for (Element arg : call.getArguments()) {
                    if (arg instanceof Operand operand && !operand.isLiteral() && !ClassType.is(operand.getType(), ClassKind.CLASS) && !ClassType.is(operand.getType(), ClassKind.THIS)) {
                        System.out.println("Argument " + arg);
                        if (!this.isParamOrLiteral(arg, method)) {
                            useSet.add(operand.getName());
                        }
                    }
                }
            }
            case BINARYOPER -> {
                BinaryOpInstruction binaryoper = (BinaryOpInstruction) inst;
                for (Element operand : binaryoper.getOperands()) {
                    if (!this.isParamOrLiteral(operand, method)) {
                        useSet.add(((Operand) operand).getName());
                    }
                }
            }
            case UNARYOPER -> {
                UnaryOpInstruction unaryoper = (UnaryOpInstruction) inst;
                if (!this.isParamOrLiteral(unaryoper.getOperand(), method)) {
                    useSet.add(((Operand) unaryoper.getOperand()).getName());
                }
            }
            case RETURN -> {
                ReturnInstruction ret = (ReturnInstruction) inst;
                ret.getOperand().ifPresent(op -> {
                    if (!this.isParamOrLiteral(op, method)){
                        if (op instanceof Operand operand && !operand.isLiteral()) {
                            useSet.add(operand.getName());
                        }
                    }
                });
            }
            case PUTFIELD -> {  // Only add the last param to the use in case is a local variable
                PutFieldInstruction putfield = (PutFieldInstruction) inst;

                // Add last param in case it is local
                var lastChild = putfield.getOperands().getLast();

                if (!this.isParamOrLiteral(lastChild, method)){
                    Operand op = (Operand) lastChild;
                    useSet.add(op.getName());
                }
            }
            case GETFIELD -> {
                // field variables are not used in register allocation: skip
            }
            case BRANCH -> {
                CondBranchInstruction branch = (CondBranchInstruction) inst;
                for (Element op : branch.getOperands()) {
                    if (!this.isParamOrLiteral(op, method)){
                        Operand operand = (Operand) op;
                        useSet.add(operand.getName());
                    }
                }
            }
            case GOTO -> {
                // no use of variables
            }
            case NOPER -> {
                SingleOpInstruction noper = (SingleOpInstruction) inst;

                Element element = noper.getSingleOperand();

                if (!this.isParamOrLiteral(element, method)){
                    Operand op = (Operand) element;
                    useSet.add(op.getName());
                }
            }
            case null, default -> {
            }
        }

        return useSet;
    }

    private boolean isParamOrLiteral(Element element, Method m) {
        if (!(element instanceof Operand op)) return true;

        for (Element element_ : m.getParams()) {
            if (element_ instanceof Operand operand) {
                if (operand.getName().equals(op.getName())) {
                    return true;
                }
            }
        }

        return false;
    }

    private Map<String, Set<String>> buildInterferenceGraph(Method method, Map<Instruction, Set<String>> def, Map<Instruction, Set<String>> liveOut) {
        Map<String, Set<String>> inferenceGraph = new HashMap<>();

        for (Instruction inst : method.getInstructions()) {
            Set<String> defSet = def.get(inst);
            Set<String> liveOutSet = liveOut.get(inst);

            // def U liveOut
            Set<String> defUout = new HashSet<>(defSet);
            defUout.addAll(liveOutSet);

            // if two nodes (variables) are connected this means that their liveness overlaps
            for (String var1 : defUout) {
                inferenceGraph.putIfAbsent(var1, new HashSet<>());
                for (String var2 : defUout) {
                    if (!var1.equals(var2)) {
                        inferenceGraph.get(var1).add(var2);
                        inferenceGraph.putIfAbsent(var2, new HashSet<>());
                        inferenceGraph.get(var2).add(var1);
                    }
                }
            }
        }

        return inferenceGraph;
    }


    private Stack<String> minimumColorNeeded(Map<String, Set<String>> graph){

        int minRegisters = 0;
        while(true){
            boolean notFound = false;
            Stack<String> stack = new Stack<>();
            // Copy the graph
            Map<String, Set<String>> graphCopy = new HashMap<>();
            for (var entry : graph.entrySet()) {
                graphCopy.put(entry.getKey(), new HashSet<>(entry.getValue()));
            }

            while (!graphCopy.isEmpty()) {
                boolean removed = false;
                for (String node : graphCopy.keySet()) {
                    if (graphCopy.get(node).size() < minRegisters) {
                        stack.push(node);

                        // Remove node from graph
                        for (String neighbor : graphCopy.get(node)) {
                            graphCopy.get(neighbor).remove(node);
                        }
                        graphCopy.remove(node);

                        removed = true;
                        break;
                    }
                }

                if (!removed) {
                    minRegisters++;
                    notFound = true;
                    break;
                }
            }
            if (notFound) continue;
            this.minK = Integer.max(this.minK, minRegisters);   // keep the highest needed
            return stack;
        }
    }

    private Map<String, Integer> colorGraph(Map<String, Set<String>> graph, int reservedRegisters, Method method) {
        Stack<String> stack = this.minimumColorNeeded(graph);

        if (this.minK > n && n != 0) {
            return null;
        }

        // Coloring
        Map<String, Integer> colors = new HashMap<>();
        while (!stack.isEmpty()) {
            String node = stack.pop();

            // Check if it is a param, in which case it does not need to be assigned a register
            boolean isParam = false;
            for (Element element : method.getParams()){
                if (element instanceof Operand operand) {
                    if (operand.getName().equals(node)) {
                        isParam = true;
                        break;
                    }
                }
            }

            if(isParam){
                continue;
            }

            // Find neighbors colors
            Set<Integer> neighborColors = this.findNeighborColors(node, graph, colors);

            // Attribute the lowest register that is available
            for (int color = reservedRegisters; color < this.minK + reservedRegisters; color++) {
                if (!neighborColors.contains(color)) {
                    colors.put(node, color);
                    break;
                }
            }
        }

        return colors;
    }

    private Set<Integer> findNeighborColors(String node, Map<String, Set<String>> graph, Map<String, Integer> colors) {
        Set<Integer> neighborColors = new HashSet<>();
        for (String neighbor : graph.get(node)) {
            if (colors.containsKey(neighbor)) {
                neighborColors.add(colors.get(neighbor));
            }
        }
        return neighborColors;
    }

}
