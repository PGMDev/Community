package dev.pgm.community.network.subs.types;

import dev.pgm.community.ignore.feature.IgnoreFeature;
import dev.pgm.community.network.Channels;
import dev.pgm.community.network.subs.NetworkSubscriber;
import java.util.UUID;
import java.util.logging.Logger;

/** IgnoreSubscriber - Invalidates cached ignored players when they change on another server */
public class IgnoreSubscriber extends NetworkSubscriber {

  private final IgnoreFeature ignores;

  public IgnoreSubscriber(IgnoreFeature ignores, String networkId, Logger logger) {
    super(Channels.IGNORE_UPDATE, networkId, logger);
    this.ignores = ignores;
  }

  @Override
  public void onReceiveUpdate(String data) {
    try {
      ignores.receiveNetworkInvalidation(UUID.fromString(data));
    } catch (IllegalArgumentException e) {
      logger.warning(String.format(
          "Invalid UUID (%s) received for message channel (%s)", data, Channels.IGNORE_UPDATE));
    }
  }
}
