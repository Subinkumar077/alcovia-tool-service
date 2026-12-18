package com.alcovia.tools;

import java.util.*;

interface ActionJournal {
  List<Map<String, Object>> read();

  void append(Map<String, Object> event);

  void clear();
}
