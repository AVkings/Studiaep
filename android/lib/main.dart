import 'package:flutter/material.dart';

import 'app.dart';
import 'superwall_setup.dart';

void main() {
  WidgetsFlutterBinding.ensureInitialized();
  configureSuperwall();
  runApp(const StudiKitEZApp());
}
