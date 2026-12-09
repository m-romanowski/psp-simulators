package dev.marcinromanowski.pspsim.kernel.routing.internal;

import dev.marcinromanowski.pspsim.kernel.routing.TheRunARequestNames;
import dev.marcinromanowski.pspsim.kernel.routing.TheRunItsQueryNames;
import jakarta.servlet.http.HttpServletRequest;
import org.jspecify.annotations.Nullable;
import org.springframework.core.MethodParameter;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

public final class TheRunItsQueryNamesResolver implements HandlerMethodArgumentResolver {

  @Override
  public boolean supportsParameter(MethodParameter parameter) {
    return TheRunItsQueryNames.class.equals(parameter.getParameterType());
  }

  @Override
  public TheRunItsQueryNames resolveArgument(
      MethodParameter parameter,
      @Nullable ModelAndViewContainer mavContainer,
      NativeWebRequest webRequest,
      @Nullable WebDataBinderFactory binderFactory) {
    HttpServletRequest asked = webRequest.getNativeRequest(HttpServletRequest.class);
    return new TheRunItsQueryNames(asked == null ? null : TheRunARequestNames.inItsQuery(asked));
  }
}
