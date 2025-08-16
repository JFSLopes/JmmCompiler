package pt.up.fe.comp2025.backend;

import org.specs.comp.ollir.*;
import org.specs.comp.ollir.type.*;
import pt.up.fe.comp.jmm.ollir.OllirResult;
import pt.up.fe.specs.util.SpecsCheck;
import pt.up.fe.specs.util.exceptions.NotImplementedException;

import java.util.HashMap;
import java.util.Map;

public class JasminUtils {

    private final OllirResult ollirResult;
    private int counterComparison = 0;

    public JasminUtils(OllirResult ollirResult) {
        // Can be useful to have if you expand this class with more methods
        this.ollirResult = ollirResult;
    }


    public String getModifier(AccessModifier accessModifier) {
        return accessModifier != AccessModifier.DEFAULT ?
                accessModifier.name().toLowerCase() + " " :
                "";
    }

    public String convertType(String type){
        StringBuilder result = new StringBuilder(type.contains("[") ? "[" : "");
        type = type.replace("[", "").replace("]", "");

        switch (type) {
            case "INT32":
                result.append("I");
                break;
            case "BOOLEAN":
                result.append("Z");
                break;
            case "VOID":
                result.append("V");
                break;
            case "STRING":
                result.append("Ljava/lang/String;");
                break;
            default:    // When is a reference to an object
                if (type.startsWith("OBJECTREF(")){
                    String importClass = type.substring("OBJECTREF(".length(), type.lastIndexOf(")"));
                    for (String import_ : ollirResult.getOllirClass().getImports()){
                        if (import_.endsWith(importClass)){
                            result.append("L").append(import_.replace(".", "/")).append(";");
                        }
                    }
                }
        }
        return result.toString();
    }

    public String storeInstruction(String type, int regNumber){
        String end = regNumber > 3 ? " " : "_";

        return switch (type) {
            case "INT32", "BOOLEAN" -> "istore" + end;
            default -> "astore" + end;
        };
    }

    public String loadInstruction(String type, int regNumber){
        String end = regNumber > 3 ? " " : "_";

        return switch (type) {
            case "INT32", "BOOLEAN" -> "iload" + end;
            default -> "aload" + end;
        };
    }

    public String returnInstruction(String type){
        return switch (type) {
            case "INT32", "BOOLEAN" -> "ireturn";
            case "VOID" -> "return";
            default -> "areturn";
        };
    }

    public int getCounterComparison (){
        return counterComparison++;
    }

    public String getImportPath(String caller){
        var imports =  ollirResult.getOllirClass().getImports();
        for (String import_ : imports){
            if (import_.endsWith(caller)){
                return import_.replace(".", "/");
            }
        }
        return caller;
    }

    public String retrieveType(String input) {
        if (input == null) return null;

        int start = input.indexOf('(');
        int end = input.indexOf(')', start);

        if (start != -1 && end != -1 && end > start + 1) {
            return input.substring(start + 1, end);
        }

        return null;
    }
}