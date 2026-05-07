package com.udacity.webcrawler.profiler;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * A method interceptor that checks whether {@link Method}s are annotated with the {@link Profiled}
 * annotation. If they are, the method interceptor records how long the method invocation took.
 */
final class ProfilingMethodInterceptor implements InvocationHandler {

  private final Clock clock;
  private final Object delegate;
  private final ProfilingState state;

  // TODO: You will need to add more instance fields and constructor arguments to this class.
  ProfilingMethodInterceptor(
          Object delegate,
          Clock clock,
          ProfilingState state) {

    this.delegate = Objects.requireNonNull(delegate);
    this.clock = Objects.requireNonNull(clock);
    this.state = Objects.requireNonNull(state);
  }

  @Override
  public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {

    // TODO: This method interceptor should inspect the called method to see if it is a profiled
    //       method. For profiled methods, the interceptor should record the start time, then
    //       invoke the method using the object that is being profiled. Finally, for profiled
    //       methods, the interceptor should record how long the method call took, using the
    //       ProfilingState methods.

    if (method.getDeclaringClass() == Object.class
            && method.getName().equals("equals")) {

      return method.invoke(delegate, args);
    }

    boolean isProfiled = method.isAnnotationPresent(Profiled.class);

    Instant start = null;

    if (isProfiled) {
      start = clock.instant();
    }

    try {

      Object result = method.invoke(delegate, args);

      if (isProfiled) {

        Instant end = clock.instant();

        state.record(
                delegate.getClass(),
                method,
                Duration.between(start, end));
      }

      return result;

    } catch (InvocationTargetException e) {

      if (isProfiled) {

        Instant end = clock.instant();

        state.record(
                delegate.getClass(),
                method,
                Duration.between(start, end));
      }

      throw e.getCause();

    } catch (IllegalAccessException e) {

      if (isProfiled) {

        Instant end = clock.instant();

        state.record(
                delegate.getClass(),
                method,
                Duration.between(start, end));
      }

      throw new RuntimeException(e);
    }
  }
}