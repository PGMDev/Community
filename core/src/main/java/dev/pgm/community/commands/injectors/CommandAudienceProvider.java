package dev.pgm.community.commands.injectors;

import dev.pgm.community.utils.CommandAudience;
import org.bukkit.command.CommandSender;
import org.jspecify.annotations.NonNull;
import tc.oc.pgm.lib.org.incendo.cloud.context.CommandContext;
import tc.oc.pgm.lib.org.incendo.cloud.injection.ParameterInjector;
import tc.oc.pgm.lib.org.incendo.cloud.util.annotation.AnnotationAccessor;

public final class CommandAudienceProvider
    implements ParameterInjector<CommandSender, CommandAudience> {

  @Override
  public @NonNull CommandAudience create(
      CommandContext<CommandSender> context, @NonNull AnnotationAccessor annotations) {
    return new CommandAudience(context.sender());
  }
}
