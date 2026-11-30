#include <Arduino.h>
#include "Gantry.h"
#include "Electromagnet.h"
#include "MultiplexorArray.h"
#include <cstring>

#define leftStepPin 2
#define leftDirPin 3
#define rightStepPin 4
#define rightDirPin 5
#define motorEnablePin 6
#define xLimitPin 8
#define yLimitPin 9
#define magnetPin1 7
#define magnetPin2 22
#define magnetDutyCycle 0.65

std::array<int, 6> sigPins = {14, 15, 16, 17, 18, 19};
std::array<int, 4> selectPins = {28, 29, 30, 31};

Gantry gantry = Gantry(leftStepPin, leftDirPin, rightStepPin, rightDirPin, motorEnablePin, xLimitPin, yLimitPin);
Electromagnet magnet = Electromagnet(magnetPin1, magnetPin2, magnetDutyCycle);
MultiplexorArray sensors = MultiplexorArray(sigPins, selectPins);
std::array<SquareState, 64> boardState;

int blackGraveyardCounter = 0;
int whiteGraveyardCounter = 0;

bool boardInitialized = false;
//mm
const double capturedPieceOffset = 28;

char serialLog[65];
int serialLogIndex = 0;



void movePiece(int startSquare, int targetSquare, bool whitePiece) {
  magnet.off();
  gantry.setSquare(startSquare);
  magnet.on(whitePiece);
  gantry.setSquare(targetSquare);
  magnet.off();
}

//the captured piece is always the opposite color to the mover, so the caller passes its color in rather than
//reading the sensor (which the capturing piece, parked next to the square, could throw off)
void buryPiece(int squareIndex, bool whitePiece) {
  gantry.setSquare(squareIndex);
  magnet.on(whitePiece);

  double graveyardX;
  double graveyardY;

  if(whitePiece) {
    graveyardX = Gantry::whiteGraveyardX;
    graveyardY = Gantry::graveyardYOffset + whiteGraveyardCounter*Gantry::graveyardSpacing;
    whiteGraveyardCounter++;
  } else {
    graveyardX = Gantry::blackGraveyardX;
    graveyardY = Gantry::graveyardYOffset + blackGraveyardCounter*Gantry::graveyardSpacing;
    blackGraveyardCounter++;
  }

  gantry.setPosition(graveyardX, graveyardY);
  magnet.off();
}

std::array<double, 2> getCapturingPieceOffset(int startSquare, int targetSquare) {
  std::array<double, 2> coords;
  int startRow = startSquare / 8;
  int startCol = startSquare % 8;
  double startX = Gantry::xZeroOffset + startCol*Gantry::squareSize;
  double startY = Gantry::yZeroOffset + startRow*Gantry::squareSize;

  int targetRow = targetSquare / 8;
  int targetCol = targetSquare % 8;
  double targetX = Gantry::xZeroOffset + targetCol*Gantry::squareSize;
  double targetY = Gantry::yZeroOffset + targetRow*Gantry::squareSize;

  double theta = atan2((targetY - startY), (targetX - startX));

  double deltaX = (targetX - startX) - capturedPieceOffset*cos(theta);
  double deltaY = (targetY - startY) - capturedPieceOffset*sin(theta);
  coords[0] = startX + deltaX;
  coords[1] = startY + deltaY;
  return coords;
}

void initialize() {
  magnet.initialize();
  gantry.initialize();
  sensors.initialize();
  boardInitialized = true;
  whiteGraveyardCounter = 0;
  blackGraveyardCounter = 0;
}

void setup() {
  Serial.begin(9600);
}

void loop() {
  bool commandRecieved = false;

  while(Serial.available() > 0) {
    bool overflow = serialLogIndex >= 64;

    char serialChar = Serial.read();

    if(serialChar == '\n') {
      serialLog[serialLogIndex] = '\0';
      serialLogIndex = 0;
      if(overflow) {
        Serial.println("ERR");
        break;
      }
      commandRecieved = true;
      break;
    } else if (serialChar == '\r' || overflow) {
      continue;
    } else {
      serialLog[serialLogIndex] = serialChar;
      serialLogIndex++;
    }
  }

  if (commandRecieved) {
    char* command = strtok(serialLog, " ");
    if(command == NULL) {
      return;
    }

    if(strcmp(command, "INIT") == 0) {
      initialize();
      Serial.println("OK");

    } else if (strcmp(command, "PING") == 0) {
        char* args = strtok(nullptr, " ");

        if(args == NULL) {
          Serial.println("ERR");
          return;
        }

        Serial.print("OK ");
        Serial.println(args);

    } else if (strcmp(command, "SCAN") == 0) {
        if(!boardInitialized) {
          Serial.println("ERR");
          return;
        }
        boardState = sensors.getBoardState();
        char response[65];

        for(int i = 0; i < 64; i++) {

          if(boardState[i] == SquareState::WHITE) {
            response[i] = 'W';
          } else if (boardState[i] == SquareState::BLACK) {
            response[i] = 'B';
          } else {
            response[i] = 'E';
          }

        } 
        response[64] = '\0';

        Serial.println(response);
    } else if (strcmp(command, "MOVE") == 0) {
        if(!boardInitialized) {
          Serial.println("ERR");
          return;
        }
        char* color = strtok(nullptr, " ");

        if (color == nullptr) {
          Serial.println("ERR");
          return;
        }
        if ((strcmp(color, "W") != 0) && (strcmp(color, "B") != 0)) {
          Serial.println("ERR");
          return;
        }

        char* startSquarePtr = strtok(nullptr, " ");
        char* targetSquarePtr = strtok(nullptr, " ");

        if(startSquarePtr == nullptr || targetSquarePtr == nullptr) {
          Serial.println("ERR");
          return;
        }

        char* endptr;

        int startSquare = strtol(startSquarePtr, &endptr, 10);
        
        if(*endptr != '\0') {
          Serial.println("ERR");
          return;
        }

        int targetSquare = strtol(targetSquarePtr, &endptr, 10);

        if(*endptr != '\0') {
          Serial.println("ERR");
          return;
        }

        if(min(startSquare, targetSquare) < 0 || max(startSquare, targetSquare) > 63) {
          Serial.println("ERR");
          return;
        }

        char* specialCase = strtok(nullptr, " ");

        if(specialCase == nullptr) {
          Serial.println("ERR");
          return;
        }

        if(*specialCase == 'N') {
          //No special case
          movePiece(startSquare, targetSquare, strcmp(color, "W") == 0);
        } else if(*specialCase == 'E') {
          //en pessant
          movePiece(startSquare, targetSquare, strcmp(color, "W") == 0);

          int capturedPieceIndex = targetSquare + ((strcmp(color, "W") == 0) ? -8 : 8);
          buryPiece(capturedPieceIndex, strcmp(color, "W") != 0);

        } else if(*specialCase == 'X') {
          //capture
          gantry.setSquare(startSquare);
          bool whitePieceCapturing = strcmp(color, "W") == 0;
          magnet.on(whitePieceCapturing);

          std::array<double, 2> offsetCoords = getCapturingPieceOffset(startSquare, targetSquare);

          gantry.setPosition(offsetCoords[0], offsetCoords[1]);
          magnet.off();
          buryPiece(targetSquare, !whitePieceCapturing);
          gantry.setPosition(offsetCoords[0], offsetCoords[1]);
          magnet.on(whitePieceCapturing);
          gantry.setSquare(targetSquare);
          magnet.off();
        } else if(*specialCase == 'C') {
          //castling
          bool whiteCastle = strcmp(color, "W") == 0;
          movePiece(startSquare, targetSquare, whiteCastle);

          int rookIndex = (targetSquare > startSquare) ? startSquare + 3 : startSquare - 4;
          int rookTargetSquare = (startSquare + targetSquare) / 2;

          gantry.setSquare(rookIndex);
          magnet.on(whiteCastle);

          double kingX = Gantry::xZeroOffset + (targetSquare % 8) * Gantry::squareSize;
          double kingY = Gantry::yZeroOffset + (targetSquare / 8) * Gantry::squareSize;

          //this will make the rook go around on the outside of the board
          double offsetYTarget = kingY + (whiteCastle ? capturedPieceOffset : -capturedPieceOffset);

          gantry.setPosition(kingX, offsetYTarget);
          gantry.setSquare(rookTargetSquare);
          magnet.off();
        } else {
          Serial.println("ERR");
          return;
        }

        Serial.println("OK");
    } else {
      Serial.println("ERR");
    }
  }
}