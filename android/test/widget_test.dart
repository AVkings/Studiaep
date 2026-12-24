import 'package:flutter/material.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:studikitez_android/app.dart';

void main() {
  testWidgets('splash introduces the StudiKitEZ mark', (tester) async {
    await tester.pumpWidget(const MaterialApp(home: SplashScreen()));

    expect(find.text('studikites'), findsOneWidget);
    expect(find.text('LEARN AT YOUR PACE'), findsOneWidget);
  });
}
