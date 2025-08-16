package pt.up.fe.comp2025.optimization;

import pt.up.fe.comp.jmm.analysis.JmmSemanticsResult;
import pt.up.fe.comp.jmm.ollir.JmmOptimization;
import pt.up.fe.comp.jmm.ollir.OllirResult;
import pt.up.fe.comp2025.CompilerConfig;
import pt.up.fe.comp2025.ConfigOptions;
import pt.up.fe.comp2025.transform.SyntaxNormalizer;

import java.util.Collections;

public class JmmOptimizationImpl implements JmmOptimization {

    @Override
    public OllirResult toOllir(JmmSemanticsResult semanticsResult) {
        // Create visitor that will generate the OLLIR code
        var visitor = new OllirGeneratorVisitor(semanticsResult.getSymbolTable());

        // Visit the AST and obtain OLLIR code
        var ollirCode = visitor.visit(semanticsResult.getRootNode());

        //System.out.println("\nOLLIR:\n\n" + ollirCode);

        return new OllirResult(semanticsResult, ollirCode, Collections.emptyList());
    }

    @Override
    public JmmSemanticsResult optimize(JmmSemanticsResult semanticsResult) {
        // Normalize the AST
        System.out.println("----- Normalizing -----");
        SyntaxNormalizer normalizer = new SyntaxNormalizer();
        normalizer.visit(semanticsResult.getRootNode(), semanticsResult.getSymbolTable());

        // If flag is not active, don't optimize code
        if (!CompilerConfig.getOptimize(semanticsResult.getConfig())) {
            return semanticsResult;
        }

        ConstantPropagationVisitor propagation = new ConstantPropagationVisitor();
        ConstantFoldingExprVisitor folding = new ConstantFoldingExprVisitor();
        do {
            folding.resetChange();
            propagation.resetChange();
            folding.visit(semanticsResult.getRootNode());
            propagation.visit(semanticsResult.getRootNode());
        } while (folding.getChange() || propagation.getChange());

        return semanticsResult;
    }

    @Override
    public OllirResult optimize(OllirResult ollirResult) {

        // If flag is not active, don't optimize code
        int n = ConfigOptions.getRegisterAllocation(ollirResult.getConfig());

        if (n >= 0) {
            RegisterAllocation registerAllocation = new RegisterAllocation(ollirResult, n);
        }

        return ollirResult;
    }


}
