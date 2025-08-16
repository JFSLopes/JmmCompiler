package pt.up.fe.comp2025.analysis.passes;

import pt.up.fe.comp.jmm.analysis.table.SymbolTable;
import pt.up.fe.comp.jmm.ast.JmmNode;
import pt.up.fe.comp.jmm.report.Report;
import pt.up.fe.comp.jmm.report.Stage;
import pt.up.fe.comp2025.analysis.AnalysisVisitor;
import pt.up.fe.comp2025.ast.Kind;
import pt.up.fe.comp2025.ast.TypeUtils;

import java.util.Set;

public class TypeExistsAndValid extends AnalysisVisitor {

    @Override
    protected void buildVisitor() {
        addVisit(Kind.TYPE, this::visitType);
        addVisit(Kind.PARAM, this::visitParam);
        addVisit(Kind.VAR_DECL, this::visitVarDecl);
    }

    /**
     * This method will visit all type where the type is defined by ID and check if that type exists
     */
    private Void visitType(JmmNode type, SymbolTable table) {
        Set<String> primitiveTypes = Set.of("int", "boolean", "String", "void");

        var name = type.get("name");
        if (!primitiveTypes.contains(name)) {
            /// This means the name=ID was used
            if (!TypeUtils.isClassType(name, table)) {
                String message = String.format("%s is not a primitive type nor a valid class", name);
                this.addReport(Report.newError(Stage.SEMANTIC, type.getLine(), type.getColumn(), message, null));
            }
        }

        /// Type cannot be a varargs, unless it belongs to a param
        if (type.get("isVararg").equals("true") && !type.getParent().getKind().equals("Param")) {
            String message = "Vararg is only valid for method parameters";
            this.addReport(Report.newError(Stage.SEMANTIC, type.getLine(), type.getColumn(), message, null));
        }
        return null;
    }

    private Void visitParam(JmmNode param, SymbolTable table) {
        return checkForVoidType(param);
    }

    private Void visitVarDecl(JmmNode varDecl, SymbolTable table) {
        checkForVoidType(varDecl);

        /// Variables cannot be varargs
        var typeNode = varDecl.getChild(0);

        if (typeNode.get("isVararg").equals("true")) {
            String message = "Variables cannot be declared Varargs";
            this.addReport(Report.newError(Stage.SEMANTIC, typeNode.getLine(), typeNode.getColumn(), message, null));
        }
        return checkForVoidType(varDecl);
    }

    private Void checkForVoidType(JmmNode node) {
        var type = node.getChild(0);

        if (type.get("name").equals("void")) {
            String message = "Variables cannot be void";
            this.addReport(Report.newError(Stage.SEMANTIC, node.getLine(), node.getColumn(), message, null));
        }

        return null;
    }
}
