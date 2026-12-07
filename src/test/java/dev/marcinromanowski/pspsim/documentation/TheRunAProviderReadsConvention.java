package dev.marcinromanowski.pspsim.documentation;

import dev.marcinromanowski.pspsim.kernel.testrun.TestRunId;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.classfile.ClassFile;
import java.lang.classfile.ClassModel;
import java.lang.classfile.CodeElement;
import java.lang.classfile.CodeModel;
import java.lang.classfile.MethodModel;
import java.lang.classfile.instruction.ConstantInstruction;
import java.lang.classfile.instruction.InvokeInstruction;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

final class TheRunAProviderReadsConvention {

  static final String THE_RUN = TestRunId.THE_PARAMETER_A_REQUEST_NAMES_IT_IN;

  static final Set<String> THE_ROUTES_WHOSE_ADDRESS_HOLDS_THE_RUN =
      Set.of("GET /autra/pix-banking/pay", "POST /autra/pix-banking/pay");

  static final Set<String> THE_REQUESTS_A_FORM_BODY_CAN_FILL =
      Set.of(
          "jakarta/servlet/ServletRequest",
          "jakarta/servlet/http/HttpServletRequest",
          "org/springframework/web/context/request/WebRequest",
          "org/springframework/web/context/request/NativeWebRequest");

  static final Set<String> THE_READS_A_FORM_BODY_CAN_FILL =
      Set.of("getParameter", "getParameterValues");

  private static final String PROVIDER_CLASSES = "dev/marcinromanowski/pspsim/provider";

  private TheRunAProviderReadsConvention() {}

  record Verdict(int classesRead, List<String> offences) {}

  static List<String> theProviderRoutesBindingTheRun(Path compiledMain) {
    List<String> binding = new ArrayList<>();
    for (RoutesInTheBuild.Route route : RoutesInTheBuild.under(compiledMain)) {
      if (route.family().startsWith(RoutesInTheBuild.PROVIDER)
          && route.parameters().stream().anyMatch(named -> THE_RUN.equals(named.name()))) {
        binding.add(route.signature());
      }
    }
    return List.copyOf(binding);
  }

  static Verdict theProviderMethodsPassingTheRunNameStraightToAParameterRead(Path compiledMain) {
    return theMethodsPassingTheRunNameStraightToAParameterReadIn(
        classFilesUnder(compiledMain.resolve(PROVIDER_CLASSES)));
  }

  static Verdict theMethodsPassingTheRunNameStraightToAParameterReadIn(List<Path> compiled) {
    List<String> offences = new ArrayList<>();
    for (Path one : compiled) {
      ClassModel model = parse(one);
      for (MethodModel method : model.methods()) {
        method
            .code()
            .ifPresent(
                code -> {
                  if (passesTheRunNameStraightToAParameterRead(code)) {
                    offences.add(
                        model.thisClass().asInternalName().replace('/', '.')
                            + "."
                            + method.methodName().stringValue());
                  }
                });
      }
    }
    return new Verdict(compiled.size(), List.copyOf(offences));
  }

  private static boolean passesTheRunNameStraightToAParameterRead(CodeModel code) {
    boolean theRunWasJustLoaded = false;
    for (CodeElement element : code) {
      if (element instanceof InvokeInstruction invoked
          && theRunWasJustLoaded
          && THE_REQUESTS_A_FORM_BODY_CAN_FILL.contains(invoked.owner().asInternalName())
          && THE_READS_A_FORM_BODY_CAN_FILL.contains(invoked.name().stringValue())) {
        return true;
      }
      if (element instanceof ConstantInstruction loaded) {
        theRunWasJustLoaded = THE_RUN.equals(loaded.constantValue());
      } else if (element instanceof InvokeInstruction) {
        theRunWasJustLoaded = false;
      }
    }
    return false;
  }

  private static ClassModel parse(Path compiled) {
    try {
      return ClassFile.of().parse(compiled);
    } catch (IOException unreadable) {
      throw new UncheckedIOException(unreadable);
    }
  }

  private static List<Path> classFilesUnder(Path root) {
    if (!Files.isDirectory(root)) {
      throw new IllegalStateException(
          root + " holds no compiled provider class, so this sweep would read nothing");
    }
    try (Stream<Path> walked = Files.walk(root)) {
      return walked.filter(path -> path.getFileName().toString().endsWith(".class")).toList();
    } catch (IOException unreadable) {
      throw new UncheckedIOException(unreadable);
    }
  }
}
