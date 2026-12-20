package dev.pgm.community.ignore;

import dev.pgm.community.feature.config.FeatureConfigImpl;
import org.bukkit.configuration.Configuration;

public class IgnoreConfig extends FeatureConfigImpl {

  public static final String KEY = "ignore";

  private int maxEntries;

  public IgnoreConfig(Configuration config) {
    super(KEY, config);
  }

  public int getMaxEntries() {
    return maxEntries;
  }

  @Override
  public void reload(Configuration config) {
    super.reload(config);
    this.maxEntries = config.getInt(getKey() + ".max-entries", 10);
  }
}
