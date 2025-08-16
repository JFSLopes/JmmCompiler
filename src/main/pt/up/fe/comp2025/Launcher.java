package pt.up.fe.comp2025;

import pt.up.fe.comp.TestUtils;
import pt.up.fe.comp.jmm.analysis.JmmSemanticsResult;
import pt.up.fe.comp.jmm.jasmin.JasminResult;
import pt.up.fe.comp.jmm.ollir.OllirResult;
import pt.up.fe.comp.jmm.parser.JmmParserResult;
import pt.up.fe.comp2025.analysis.JmmAnalysisImpl;
import pt.up.fe.comp2025.backend.JasminBackendImpl;
import pt.up.fe.comp2025.optimization.ConstantFoldingExprExtraVisitor;
import pt.up.fe.comp2025.optimization.ConstantFoldingExprVisitor;
import pt.up.fe.comp2025.optimization.JmmOptimizationImpl;
import pt.up.fe.comp2025.parser.JmmParserImpl;
import pt.up.fe.comp2025.transform.SyntaxNormalizer;
import pt.up.fe.specs.util.SpecsIo;
import pt.up.fe.specs.util.SpecsSystem;

import java.io.File;
import java.util.Map;

public class Launcher {

    public static void main(String[] args) {
        SpecsSystem.programStandardInit();

        Map<String, String> config = CompilerConfig.parseArgs(args);

        var inputFile = CompilerConfig.getInputFile(config).orElseThrow();
        if (!inputFile.isFile()) {
            throw new RuntimeException("Option '-i' expects a path to an existing input file, got '" + args[0] + "'.");
        }
        String code = SpecsIo.read(inputFile);

        // Parsing stage
        System.out.println("----- Parsing -----");
        JmmParserImpl parser = new JmmParserImpl();
        JmmParserResult parserResult = parser.parse(code, config);
        TestUtils.noErrors(parserResult.getReports());

        // Semantic Analysis stage
        System.out.println("----- Jmm Analysis -----");
        JmmAnalysisImpl sema = new JmmAnalysisImpl();
        JmmSemanticsResult semanticsResult = sema.semanticAnalysis(parserResult);
        TestUtils.noErrors(semanticsResult.getReports());

        // Optimization stage
        System.out.println("----- Optimizing -----");
        JmmOptimizationImpl ollirGen = new JmmOptimizationImpl();
        semanticsResult = ollirGen.optimize(semanticsResult);
        System.out.println(semanticsResult.getRootNode().toTree());

        // Extra AST Optimizations
        if(ConfigOptions.getExtra(semanticsResult.getConfig())){
            System.out.println("----- Extra Optimizations -----");
            ConstantFoldingExprExtraVisitor visitor = new ConstantFoldingExprExtraVisitor();
            visitor.extraOptimizations(semanticsResult);
            System.out.println(semanticsResult.getRootNode().toTree());

        }


        // Generating ollir code
        System.out.println("----- OLLIR Gen -----");
        OllirResult ollirResult = ollirGen.toOllir(semanticsResult);
        TestUtils.noErrors(ollirResult.getReports());
        System.out.println(ollirResult.getOllirCode());

        // OLLIR Optimization stage
        System.out.println("----- Optimizing OLLIR -----");
        ollirResult = ollirGen.optimize(ollirResult);
        TestUtils.noErrors(ollirResult.getReports());
        System.out.println(ollirResult.getOllirCode());

        // Code generation stage
        JasminBackendImpl jasminGen = new JasminBackendImpl();
        JasminResult jasminResult = jasminGen.toJasmin(ollirResult);
        TestUtils.noErrors(jasminResult.getReports());

        // Print Jasmin code
        System.out.println(jasminResult.getJasminCode());
        System.out.println("RESULT: " + jasminResult.run());

    }

}
