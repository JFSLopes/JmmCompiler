package pt.up.fe.comp2025.backend;

import org.specs.comp.ollir.*;
import org.specs.comp.ollir.inst.*;
import org.specs.comp.ollir.tree.TreeNode;
import org.specs.comp.ollir.type.ArrayType;
import org.specs.comp.ollir.type.ClassType;
import pt.up.fe.comp.jmm.ollir.OllirResult;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.specs.util.classmap.FunctionClassMap;
import pt.up.fe.specs.util.exceptions.NotImplementedException;
import pt.up.fe.specs.util.utilities.StringLines;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Generates Jasmin code from an OllirResult.
 * <p>
 * One JasminGenerator instance per OllirResult.
 */
public class JasminGenerator {

    private static final String NL = "\n";
    private static final String TAB = "   ";

    private final OllirResult ollirResult;

    List<Report> reports;

    String code;

    Method currentMethod;

    boolean arrayIndexLHS = false;

    int stackSize = 0;

    private final JasminUtils types;

    private final FunctionClassMap<TreeNode, String> generators;

    public JasminGenerator(OllirResult ollirResult) {
        this.ollirResult = ollirResult;

        reports = new ArrayList<>();
        code = null;
        currentMethod = null;

        types = new JasminUtils(ollirResult);

        this.generators = new FunctionClassMap<>();
        generators.put(ClassUnit.class, this::generateClassUnit);


        generators.put(OpCondInstruction.class, this::generateOpCond);
        generators.put(GotoInstruction.class, this::generateGoto);
        generators.put(SingleOpCondInstruction.class, this::generateSingleOpCond);
        generators.put(PutFieldInstruction.class, this::generatePutfield);
        generators.put(GetFieldInstruction.class, this::generateGetfield);
        generators.put(ArrayLengthInstruction.class, this::generateArrayLength);
        generators.put(InvokeStaticInstruction.class, this::generateStaticCall);
        generators.put(InvokeSpecialInstruction.class, this::generateSpecialCall);
        generators.put(InvokeVirtualInstruction.class, this::generateVirtualCall);
        generators.put(NewInstruction.class, this::generateNewCall);
        generators.put(AssignInstruction.class, this::generateAssign);
        generators.put(Method.class, this::generateMethod);
        generators.put(BinaryOpInstruction.class, this::generateBinaryOp);
        generators.put(UnaryOpInstruction.class, this::generateUnaryOp);
        generators.put(SingleOpInstruction.class, this::generateSingleOp);
        generators.put(ReturnInstruction.class, this::generateReturn);
        generators.put(LiteralElement.class, this::generateLiteral);
        generators.put(Operand.class, this::generateOperand);
    }

    private String apply(TreeNode node) {
        var code = new StringBuilder();

        // Print the corresponding OLLIR code as a comment
        //code.append("; ").append(node).append(NL);

        code.append(generators.apply(node));

        return code.toString();
    }


    public List<Report> getReports() {
        return reports;
    }

    public String build() {

        // This way, build is idempotent
        if (code == null) {
            code = apply(ollirResult.getOllirClass());
        }

        return code;
    }


    private String generateClassUnit(ClassUnit classUnit) {

        var code = new StringBuilder();

        // generate class name
        var className = ollirResult.getOllirClass().getClassName();
        code.append(".class ").append(className).append(NL).append(NL);

        var fullSuperClass = ollirResult.getOllirClass().getSuperClass() == null ? "java/lang/Object" : types.getImportPath(ollirResult.getOllirClass().getSuperClass());
        code.append(".super ").append(fullSuperClass).append(NL);

        // Append fields, if any
        for (var field : classUnit.getFields()) {
            String type = types.convertType(field.getFieldType().toString());
            String scope = types.getModifier(field.getFieldAccessModifier());
            code.append(".field ").append(scope.toLowerCase()).append(" \'").append(field.getFieldName()).append("\' ").append(type).append(NL);
        }

        // generate a single constructor method
        var defaultConstructor = """
                ;default constructor
                .method public <init>()V
                    aload_0
                    invokespecial %s/<init>()V
                    return
                .end method
                """.formatted(fullSuperClass);
        code.append(defaultConstructor);

        // generate code for all other methods
        for (var method : ollirResult.getOllirClass().getMethods()) {

            // Ignore constructor, since there is always one constructor
            // that receives no arguments, and has been already added
            // previously
            if (method.isConstructMethod()) {
                continue;
            }

            code.append(apply(method));
        }

        return code.toString();
    }

    private String generateOpCond(OpCondInstruction instruction) {
        stackSize = Integer.max(stackSize, 1);
        StringBuilder code = new StringBuilder();

        // Append
        code.append(apply(instruction.getCondition())).append(NL);
        // Add the ifne
        code.append("ifne ").append(instruction.getLabel()).append(NL);

        return code.toString();
    }

    private String generateGoto(GotoInstruction instruction) {
        stackSize = Integer.max(stackSize, 0);
        return "goto " + instruction.getLabel();
    }

    private String generateSingleOpCond(SingleOpCondInstruction instruction) {
        stackSize = Integer.max(stackSize, 1);
        StringBuilder code = new StringBuilder();
        // Add the condition code
        code.append(apply(instruction.getCondition().getSingleOperand()));

        // Add the ifne
        code.append("ifne ").append(instruction.getLabel()).append(NL);

        return code.toString();
    }

    private String generatePutfield(PutFieldInstruction fieldInstruction) {
        stackSize = Integer.max(stackSize, 2);
        StringBuilder code = new StringBuilder();
        Operand this_ = fieldInstruction.getObject();
        Element value = fieldInstruction.getValue();
        Operand field = fieldInstruction.getField();

        code.append(apply(this_));
        code.append(apply(value));

        String className = ollirResult.getOllirClass().getClassName();
        String fieldName = fieldInstruction.getField().getName();
        String type = types.convertType(field.getType().toString());
        code.append("putfield ").append(className).append("/").append(fieldName).append(" ").append(type).append(NL);

        return code.toString();
    }

    private String generateGetfield(GetFieldInstruction fieldInstruction) {
        stackSize = Integer.max(stackSize, 1);
        StringBuilder code = new StringBuilder();
        Operand this_ = fieldInstruction.getObject();

        code.append(apply(this_));

        String className = ollirResult.getOllirClass().getClassName();
        String fieldName = fieldInstruction.getField().getName();
        String type = types.convertType(fieldInstruction.getFieldType().toString());
        code.append("getfield ").append(className).append("/").append(fieldName).append(" ").append(type).append(NL);
        return code.toString();
    }


    private String generateMethod(Method method) {
        //System.out.println("STARTING METHOD " + method.getMethodName());
        // set method
        currentMethod = method;
        stackSize = 0;

        var code = new StringBuilder();

        // calculate modifier
        var modifier = types.getModifier(method.getMethodAccessModifier());
        modifier += (method.isStaticMethod() ? "static " : "");

        var methodName = method.getMethodName();

        var params = currentMethod.getParams();
        var returnType = types.convertType(currentMethod.getReturnType().toString());
        StringBuilder paramTypes = new StringBuilder();
        for (var param : params){
            paramTypes.append(types.convertType(param.getType().toString()));

        }

        code.append("\n.method ").append(modifier)
                .append(methodName).append("(").append(paramTypes).append(")").append(returnType).append(NL);


        var instructionsCode = new StringBuilder();
        for (var inst : method.getInstructions()) {
            // if it has a label, add it
            for (Map.Entry<String, Instruction> entry : method.getLabels().entrySet()) {
                if (entry.getValue().equals(inst)) {
                    String label = entry.getKey();
                    instructionsCode.append(label).append(":").append(NL);
                    break;
                }
            }

            var instCode = StringLines.getLines(apply(inst)).stream()
                    .collect(Collectors.joining(NL + TAB, TAB, NL));

            instructionsCode.append(instCode);

            // If the instruction is a call, then the result it produces is never used unless is void, because it does not load the result to the stack
            if (inst instanceof CallInstruction call && !call.getReturnType().toString().equals(OperandType.VOID.toString())) {
                instructionsCode.append(TAB).append("pop").append(NL);
            }
        }

        // Add limits
        int registerNumber = method.getVarTable().values().stream().mapToInt(Descriptor::getVirtualReg).max().orElse(-1) + 1;
        code.append(TAB).append(".limit stack ").append(stackSize).append(NL);
        code.append(TAB).append(".limit locals ").append(registerNumber).append(NL);

        //Add instructions
        code.append(instructionsCode);

        code.append(".end method\n");

        // unset method
        currentMethod = null;
        //System.out.println("ENDING METHOD " + method.getMethodName());
        return code.toString();
    }

    private String generateAssign(AssignInstruction assign) {
        var code = new StringBuilder();
        var lhs = assign.getDest();

        if (!(lhs instanceof ArrayOperand)){    // Normal assign
            // Check if the "iinc" can be used
            String iincInst = this.iinc(assign);
            if (iincInst != null) {
                stackSize = Integer.max(stackSize, 0);
                code.append(iincInst).append(NL);
                return code.toString();
            }

            stackSize = Integer.max(stackSize, 1);
            // Add the rhs
            code.append(apply(assign.getRhs()));

            var operand = (Operand) lhs;
            var reg = currentMethod.getVarTable().get(operand.getName());

            // get the store instruction
            var storeInstruction = types.storeInstruction(operand.getType().toString(), reg.getVirtualReg());
            code.append(storeInstruction).append(reg.getVirtualReg()).append(NL);

        } else {    // Array assign
            stackSize = Integer.max(stackSize, 3);
            // Add the index and load the array register
            this.arrayIndexLHS = true;  // used so it does not add the "iaload" at the end
            code.append(apply(lhs));
            this.arrayIndexLHS = false;

            // Add the rhs
            code.append(apply(assign.getRhs()));

            code.append("iastore").append(NL);
        }

        return code.toString();
    }

    private String generateSingleOp(SingleOpInstruction singleOp) {
        return apply(singleOp.getSingleOperand());
    }

    private String generateLiteral(LiteralElement literal) {
        stackSize = Integer.max(stackSize, 1);
        try {
            int value = Integer.parseInt(literal.getLiteral());

            String str;
            if (value >= -1 && value <= 5) {
                str = "iconst_" + (value == -1 ? "m1" : value);
            } else if (value >= -(1<<7) && value <= (1<<7)-1) {
                str = "bipush " + (value);
            } else if (value >= -(1<<15) && value <= (1<<15)-1) {
                str = "sipush " + (value);
            } else {
                str = "ldc " + (value);
            }
            return str + NL;
        } catch (NumberFormatException e) {
            throw new Error(e);
        }
    }

    private String generateOperand(Operand operand) {
        stackSize = Integer.max(stackSize, 1);
        // get register
        var reg = currentMethod.getVarTable().get(operand.getName());
        //get load instructions
        var loadInstruction = types.loadInstruction(reg.getVarType().toString(), reg.getVirtualReg());

        String index = "";
        if (operand instanceof ArrayOperand array){ // If it is an array assign, the index must be visited
            index = apply(array.getIndexOperands().getFirst());

            // If it is being used outside an assign, it must add "iaload"
            if (!this.arrayIndexLHS) index += "iaload" + NL;
        }
        return loadInstruction + reg.getVirtualReg() + NL + index;
    }

    private String generateUnaryOp(UnaryOpInstruction unaryOp) {
        stackSize = Integer.max(stackSize, 2);
        StringBuilder code = new StringBuilder();
        code.append(apply(unaryOp.getOperand()));
        code.append("iconst_1").append(NL); // Neutral element
        code.append("ixor").append(NL);
        return code.toString();
    }

    private String generateBinaryOp(BinaryOpInstruction binaryOp) {
        var code = new StringBuilder();

        // Check if it can use a low-cost instruction
        String lowCost = this.opCondLowCost(binaryOp);
        stackSize = Integer.max(stackSize, 1);
        if (lowCost != null) {
            code.append(lowCost).append(NL);
            return code.toString();
        }

        stackSize = Integer.max(stackSize, 2);

        // load values on the left and on the right
        code.append(apply(binaryOp.getLeftOperand()));
        code.append(apply(binaryOp.getRightOperand()));

        // TODO: Hardcoded for int type, needs to be expanded
        var typePrefix = "i";

        // apply operation
        String op;
        switch (binaryOp.getOperation().getOpType()) {
            case ADD:
                op = "add";
                break;
            case SUB:
                op = "sub";
                break;
            case MUL:
                op = "mul";
                break;
            case DIV:
                op = "div";
                break;
            default:
                op = dealWithComparison(binaryOp.getOperation().getOpType());
                return code.append(op).toString();
        }

        code.append(typePrefix).append(op).append(NL);

        return code.toString();
    }

    private String generateReturn(ReturnInstruction returnInst) {
        stackSize = Integer.max(stackSize, 1);
        var code = new StringBuilder();

        //get return instruction
        var returnInstruction = types.returnInstruction(returnInst.getReturnType().toString());

        // Append extra computation if it is not void
        if (returnInst.hasReturnValue()) {
            code.append(apply(returnInst.getOperand().get()));
        }
        // Append the return type
        code.append(returnInstruction).append(NL);

        return code.toString();
    }

    private String generateStaticCall(InvokeStaticInstruction invokeInst) {
        stackSize = Integer.max(stackSize, invokeInst.getArguments().size());
        StringBuilder code = new StringBuilder();
        StringBuilder args = new StringBuilder();

        // Load the parameters
        for (Element arg : invokeInst.getArguments()) {
            code.append(apply(arg));
            args.append(types.convertType(arg.getType().toString()));
        }

        // Call the function
        Operand caller = (Operand) invokeInst.getCaller();
        String path = types.getImportPath(caller.getName());
        String type = types.convertType(invokeInst.getReturnType().toString());
        String methodName = invokeInst.getMethodName() instanceof LiteralElement literal ? literal.getLiteral() : "INVALID";

        code.append("invokestatic ").append(path).append("/").append(methodName).append("(").append(args).append(")").append(type).append(NL);
        return code.toString();
    }

    private String generateNewCall(NewInstruction invokeInst) {
        StringBuilder code = new StringBuilder();
        // Allocate object, if not array
       if (invokeInst.getReturnType() instanceof ArrayType){
           stackSize = Integer.max(stackSize, 1);
           // Push the array size
           code.append(apply(invokeInst.getArguments().getFirst()));
           code.append("newarray int").append(NL);
       } else {
           stackSize = Integer.max(stackSize, 0);
           Operand caller = (Operand) invokeInst.getCaller();
           String name = types.getImportPath(caller.getName());
           code.append("new ").append(name).append(NL);
       }

        return code.toString();
    }

    private String generateSpecialCall(InvokeSpecialInstruction invokeInst) {
        stackSize = Integer.max(stackSize, 1);
        StringBuilder code = new StringBuilder();
        // Store in the register and them load it
        Operand caller = (Operand) invokeInst.getCaller();
        String typeName = types.retrieveType(caller.getType().toString());
        var reg = currentMethod.getVarTable().get(caller.getName());

        // Load register
        code.append(types.loadInstruction(typeName, reg.getVirtualReg())).append(reg.getVirtualReg()).append(NL);

        String className = caller.getType() instanceof ClassType classType ? classType.getName() : "INVALID";
        code.append("invokenonvirtual ").append(types.getImportPath(className)).append("/<init>()V").append(NL);
        return code.toString();
    }

    private String generateVirtualCall(InvokeVirtualInstruction invokeInst) {
        stackSize = Integer.max(stackSize, invokeInst.getArguments().size() + 1);
        StringBuilder code = new StringBuilder();
        StringBuilder args = new StringBuilder();

        // Load the register
        code.append(apply(invokeInst.getCaller()));

        // Load the parameters
        for (Element arg : invokeInst.getArguments()) {
            code.append(apply(arg));
            args.append(types.convertType(arg.getType().toString()));
        }

        // Call the function
        String type = types.convertType(invokeInst.getReturnType().toString());
        String callerType = types.retrieveType(invokeInst.getCaller().getType().toString());
        String methodName = invokeInst.getMethodName() instanceof LiteralElement literal ? literal.getLiteral() : "INVALID";

        code.append("invokevirtual ").append(types.getImportPath(callerType)).append("/").append(methodName).append("(").append(args).append(")").append(type).append(NL);

        return code.toString();
    }

    private String generateArrayLength(ArrayLengthInstruction arrayLengthInstruction) {
        stackSize = Integer.max(stackSize, 1);
        StringBuilder code = new StringBuilder();
        code.append(apply(arrayLengthInstruction.getCaller()))
            .append("arraylength").append(NL);
        return code.toString();
    }

    private String dealWithComparison(OperationType op){
        int comparison = types.getCounterComparison();

        String operator = switch (op) {
            case LTH -> "if_icmplt";
            case GTH -> "if_icmpgt";
            case GTE -> "if_icmpge";
            default -> throw new NotImplementedException(op.toString());
        };

        StringBuilder code = new StringBuilder();
        code.append(operator).append(" j_true_").append(comparison).append(NL)
            .append("iconst_0").append(NL)
            .append("goto j_end").append(comparison).append(NL)
            .append("j_true_").append(comparison).append(":").append(NL)
            .append("iconst_1").append(NL)
            .append("j_end").append(comparison).append(":").append(NL);
        return code.toString();
    }

    private String iinc(AssignInstruction assign) {
        if (assign.getDest() instanceof ArrayOperand) return null;  // Only used in normal assignments

        String variable = assign.getDest() instanceof Operand op ? op.getName() : null;
        if (variable == null) return null;

        BinaryOpInstruction rhs = assign.getRhs() instanceof BinaryOpInstruction op ? op : null;
        if (rhs == null) return null;

        Element left = rhs.getLeftOperand();
        Element right = rhs.getRightOperand();

        boolean leftIsTargetVar = left instanceof Operand op && op.getName().equals(variable);
        boolean rightIsTargetVar = right instanceof Operand op && op.getName().equals(variable);

        boolean leftIsLiteral = left instanceof LiteralElement;
        boolean rightIsLiteral = right instanceof LiteralElement;

        int literalValue = 0;
        boolean literalInRange = false;

        if (leftIsTargetVar && rightIsLiteral) {
            literalValue = Integer.parseInt(((LiteralElement) right).getLiteral());
            literalInRange = literalValue >= -128 && literalValue <= 127;
        } else if (rightIsTargetVar && leftIsLiteral) {
            literalValue = Integer.parseInt(((LiteralElement) left).getLiteral());
            literalInRange = literalValue >= -128 && literalValue <= 127;
        }

        if ((leftIsTargetVar || rightIsTargetVar) && literalInRange) {
            int register = currentMethod.getVarTable().get(variable).getVirtualReg();
            return "iinc " + register + " " + literalValue + NL;
        }
        return null;
    }

    private String opCondLowCost(BinaryOpInstruction instruction){
        // The operation must be <, >, >= or <=
        String zeroComparison;
        switch (instruction.getOperation().getOpType()) {
            case LTH -> zeroComparison = "iflt";
            case GTH -> zeroComparison = "ifgt";
            case LTE -> zeroComparison = "ifle";
            case GTE -> zeroComparison = "ifge";
            default -> {
                return null;
            }
        }

        var left = instruction.getLeftOperand();
        var right = instruction.getRightOperand();

        boolean leftIs0 = left instanceof LiteralElement l && l.getLiteral().equals("0");
        boolean rightIs0 = right instanceof LiteralElement r && r.getLiteral().equals("0");

        if (leftIs0 == rightIs0) return null; // Only one can be 0

        Element nonZero = leftIs0 ? right : left;
        int compId = types.getCounterComparison(); // Unique label ID
        StringBuilder code = new StringBuilder();

        // Push non-zero operand
        code.append(apply(nonZero))
                .append(zeroComparison).append(" j_true_").append(compId).append(NL)
                .append("iconst_0").append(NL)
                .append("goto j_end").append(compId).append(NL)
                .append("j_true_").append(compId).append(":").append(NL)
                .append("iconst_1").append(NL)
                .append("j_end").append(compId).append(":").append(NL);

        return code.toString();
    }
}