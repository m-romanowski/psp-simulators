package dev.marcinromanowski.pspsim.kernel.routing;

import dev.marcinromanowski.pspsim.kernel.clock.SimulatorClock;
import dev.marcinromanowski.pspsim.kernel.routing.internal.JdbcRouteAliases;
import dev.marcinromanowski.pspsim.kernel.routing.internal.RouteAliasFilter;
import dev.marcinromanowski.pspsim.kernel.routing.internal.TheRunItsQueryNamesResolver;
import jakarta.servlet.Filter;
import java.util.List;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration(proxyBeanMethods = false)
public class RoutingConfiguration {

  @Bean
  public RouteAliases routeAliases(JdbcClient jdbc, SimulatorClock clock) {
    return new JdbcRouteAliases(jdbc, clock);
  }

  @Bean
  public FilterRegistrationBean<Filter> routeAliasFilter(RouteAliases aliases) {
    FilterRegistrationBean<Filter> registration =
        new FilterRegistrationBean<>(new RouteAliasFilter(aliases));
    registration.addUrlPatterns("/*");
    registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 100);
    return registration;
  }

  @Bean
  public WebMvcConfigurer theRunItsQueryNamesArgument() {
    return new WebMvcConfigurer() {
      @Override
      public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(new TheRunItsQueryNamesResolver());
      }
    };
  }
}
