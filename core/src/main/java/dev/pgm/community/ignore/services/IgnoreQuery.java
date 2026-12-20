package dev.pgm.community.ignore.services;

public interface IgnoreQuery {

  String TABLE_NAME = "ignores";
  String TABLE_FIELDS = "(id VARCHAR(36) PRIMARY KEY, "
      + "player VARCHAR(36), "
      + "target VARCHAR(36), "
      + "nick VARCHAR(16), "
      + "ignoreDate LONG)";

  String INSERT_IGNORE_QUERY =
      "INSERT INTO " + TABLE_NAME + "(id, player, target, nick, ignoreDate) VALUES (?, ?, ?, ?, ?)";

  String SELECT_IGNORES_QUERY = "SELECT * FROM " + TABLE_NAME + " WHERE player = ?";

  String DELETE_IGNORE_QUERY = "DELETE FROM " + TABLE_NAME + " WHERE id = ?";
}
