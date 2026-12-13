#!/bin/zsh
mvn clean verify org.sonarsource.scanner.maven:sonar-maven-plugin:sonar \
  -Dsonar.projectKey=Poker \
  -Dsonar.projectName='Poker' \
  -Dsonar.host.url=http://localhost:9000 \
  -Dsonar.token=sqp_08c8a4550f835809c5521e83f1b71eeae5932649
echo "powinno być"