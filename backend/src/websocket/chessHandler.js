/**
 * 象棋 WebSocket 处理器
 */

const rooms = new Map(); // roomId -> { players: [], gameState }

class ChessRoom {
  constructor(roomId) {
    this.roomId = roomId;
    this.players = []; // [{ws, playerId, color, ready}]
    this.gameState = {
      board: this.getInitialBoard(),
      currentTurn: 'red',
      moveHistory: [],
      isGameOver: false,
      winner: null
    };
  }

  getInitialBoard() {
    // 返回初始棋盘状态
    return {
      pieces: [
        // 黑方
        { type: 'rook', color: 'black', x: 0, y: 0 },
        { type: 'knight', color: 'black', x: 1, y: 0 },
        { type: 'bishop', color: 'black', x: 2, y: 0 },
        { type: 'advisor', color: 'black', x: 3, y: 0 },
        { type: 'king', color: 'black', x: 4, y: 0 },
        { type: 'advisor', color: 'black', x: 5, y: 0 },
        { type: 'bishop', color: 'black', x: 6, y: 0 },
        { type: 'knight', color: 'black', x: 7, y: 0 },
        { type: 'rook', color: 'black', x: 8, y: 0 },
        { type: 'cannon', color: 'black', x: 1, y: 2 },
        { type: 'cannon', color: 'black', x: 7, y: 2 },
        { type: 'pawn', color: 'black', x: 0, y: 3 },
        { type: 'pawn', color: 'black', x: 2, y: 3 },
        { type: 'pawn', color: 'black', x: 4, y: 3 },
        { type: 'pawn', color: 'black', x: 6, y: 3 },
        { type: 'pawn', color: 'black', x: 8, y: 3 },
        // 红方
        { type: 'rook', color: 'red', x: 0, y: 9 },
        { type: 'knight', color: 'red', x: 1, y: 9 },
        { type: 'bishop', color: 'red', x: 2, y: 9 },
        { type: 'advisor', color: 'red', x: 3, y: 9 },
        { type: 'king', color: 'red', x: 4, y: 9 },
        { type: 'advisor', color: 'red', x: 5, y: 9 },
        { type: 'bishop', color: 'red', x: 6, y: 9 },
        { type: 'knight', color: 'red', x: 7, y: 9 },
        { type: 'rook', color: 'red', x: 8, y: 9 },
        { type: 'cannon', color: 'red', x: 1, y: 7 },
        { type: 'cannon', color: 'red', x: 7, y: 7 },
        { type: 'pawn', color: 'red', x: 0, y: 6 },
        { type: 'pawn', color: 'red', x: 2, y: 6 },
        { type: 'pawn', color: 'red', x: 4, y: 6 },
        { type: 'pawn', color: 'red', x: 6, y: 6 },
        { type: 'pawn', color: 'red', x: 8, y: 6 }
      ]
    };
  }

  addPlayer(ws, playerId) {
    const color = this.players.length === 0 ? 'red' : 'black';
    this.players.push({ ws, playerId, color, ready: false });
    return color;
  }

  removePlayer(playerId) {
    this.players = this.players.filter(p => p.playerId !== playerId);
    if (this.players.length === 0) {
      rooms.delete(this.roomId);
    }
  }

  getPlayer(playerId) {
    return this.players.find(p => p.playerId === playerId);
  }

  setPlayerReady(playerId, ready) {
    const player = this.getPlayer(playerId);
    if (player) {
      player.ready = ready;
    }
  }

  allPlayersReady() {
    return this.players.length === 2 && this.players.every(p => p.ready);
  }

  broadcast(message, excludePlayerId = null) {
    this.players.forEach(player => {
      if (player.playerId !== excludePlayerId) {
        try {
          player.ws.send(JSON.stringify(message));
        } catch (error) {
          console.error('广播消息失败:', error);
        }
      }
    });
  }

  sendToPlayer(playerId, message) {
    const player = this.getPlayer(playerId);
    if (player) {
      try {
        player.ws.send(JSON.stringify(message));
      } catch (error) {
        console.error('发送消息失败:', error);
      }
    }
  }

  makeMove(playerId, fromX, fromY, toX, toY) {
    const player = this.getPlayer(playerId);
    if (!player) return { success: false, message: '玩家不存在' };

    // 检查是否轮到该玩家
    if (this.gameState.currentTurn !== player.color) {
      return { success: false, message: '还没轮到你走棋' };
    }

    // 验证移动是否合法（这里简化处理，实际应该调用象棋引擎验证）
    const valid = this.validateMove(fromX, fromY, toX, toY, player.color);
    if (!valid) {
      return { success: false, message: '非法移动' };
    }

    // 执行移动
    const piece = this.gameState.board.pieces.find(
      p => p.x === fromX && p.y === fromY && p.color === player.color
    );

    if (!piece) {
      return { success: false, message: '找不到棋子' };
    }

    // 检查是否吃子
    const capturedPiece = this.gameState.board.pieces.find(
      p => p.x === toX && p.y === toY
    );

    if (capturedPiece) {
      this.gameState.board.pieces = this.gameState.board.pieces.filter(
        p => !(p.x === toX && p.y === toY)
      );

      // 检查是否吃掉将/帅
      if (capturedPiece.type === 'king') {
        this.gameState.isGameOver = true;
        this.gameState.winner = player.color;
      }
    }

    // 更新棋子位置
    piece.x = toX;
    piece.y = toY;

    // 记录移动
    this.gameState.moveHistory.push({
      playerId,
      from: { x: fromX, y: fromY },
      to: { x: toX, y: toY },
      captured: capturedPiece ? capturedPiece.type : null,
      timestamp: Date.now()
    });

    // 切换回合
    this.gameState.currentTurn = this.gameState.currentTurn === 'red' ? 'black' : 'red';

    return { success: true };
  }

  validateMove(fromX, fromY, toX, toY, color) {
    // 简化的移动验证（实际应该实现完整的象棋规则）
    const piece = this.gameState.board.pieces.find(
      p => p.x === fromX && p.y === fromY && p.color === color
    );

    if (!piece) return false;

    // 检查目标位置是否有自己的棋子
    const targetPiece = this.gameState.board.pieces.find(
      p => p.x === toX && p.y === toY
    );

    if (targetPiece && targetPiece.color === color) return false;

    // 这里应该根据棋子类型验证移动规则
    // 暂时简化处理，允许任意移动
    return true;
  }

  getGameState() {
    return {
      type: 'gameState',
      data: {
        board: this.gameState.board,
        currentTurn: this.gameState.currentTurn,
        moveHistory: this.gameState.moveHistory,
        isGameOver: this.gameState.isGameOver,
        winner: this.gameState.winner,
        players: this.players.map(p => ({
          playerId: p.playerId,
          color: p.color,
          ready: p.ready
        }))
      }
    };
  }
}

function handleChessConnection(ws, req) {
  const url = new URL(req.url, `http://${req.headers.host}`);
  // URL 格式: /ws/chess/{roomId}?playerId={playerId}（兼容 /chess/{roomId}）
  const pathParts = url.pathname.split('/').filter(Boolean); // ['ws','chess',roomId] 或 ['chess',roomId]
  const roomId = pathParts[pathParts.length - 1] || url.searchParams.get('roomId');
  const playerId = url.searchParams.get('playerId');

  if (!roomId || !playerId) {
    ws.send(JSON.stringify({ type: 'error', message: '缺少 roomId 或 playerId' }));
    ws.close();
    return;
  }

  // 获取或创建房间
  let room = rooms.get(roomId);
  if (!room) {
    room = new ChessRoom(roomId);
    rooms.set(roomId, room);
  }

  // 检查房间是否已满
  if (room.players.length >= 2 && !room.getPlayer(playerId)) {
    ws.send(JSON.stringify({ type: 'error', message: '房间已满' }));
    ws.close();
    return;
  }

  // 添加玩家
  const color = room.addPlayer(ws, playerId);

  console.log(`玩家 ${playerId} 加入房间 ${roomId}，颜色: ${color}`);

  // 发送加入成功消息
  ws.send(JSON.stringify({
    type: 'joined',
    data: {
      roomId,
      playerId,
      color,
      message: '成功加入房间'
    }
  }));

  // 广播玩家加入消息
  room.broadcast({
    type: 'playerJoined',
    data: {
      playerId,
      color,
      playerCount: room.players.length
    }
  }, playerId);

  // 发送当前游戏状态
  ws.send(JSON.stringify(room.getGameState()));

  // 处理消息
  ws.on('message', (message) => {
    try {
      const data = JSON.parse(message);
      handleChessMessage(ws, room, playerId, data);
    } catch (error) {
      console.error('解析消息失败:', error);
      ws.send(JSON.stringify({ type: 'error', message: '消息格式错误' }));
    }
  });

  // 处理断开连接
  ws.on('close', () => {
    console.log(`玩家 ${playerId} 断开连接`);
    room.removePlayer(playerId);
    room.broadcast({
      type: 'playerLeft',
      data: { playerId }
    });
  });
}

function handleChessMessage(ws, room, playerId, data) {
  const { type, payload } = data;

  switch (type) {
    case 'playerReady':
      room.setPlayerReady(playerId, payload.ready);
      room.broadcast({
        type: 'playerReady',
        data: { playerId, ready: payload.ready }
      });

      // 检查是否所有玩家都准备好了
      if (room.allPlayersReady()) {
        room.broadcast({
          type: 'gameStart',
          data: room.getGameState().data
        });
      }
      break;

    case 'chessMove':
      const { fromX, fromY, toX, toY } = payload;
      const result = room.makeMove(playerId, fromX, fromY, toX, toY);

      if (result.success) {
        // 广播移动给所有玩家
        room.broadcast({
          type: 'chessMove',
          data: {
            playerId,
            from: { x: fromX, y: fromY },
            to: { x: toX, y: toY },
            currentTurn: room.gameState.currentTurn,
            isGameOver: room.gameState.isGameOver,
            winner: room.gameState.winner
          }
        });
      } else {
        // 发送错误消息给玩家
        ws.send(JSON.stringify({
          type: 'error',
          message: result.message
        }));
      }
      break;

    case 'chessResign':
      const player = room.getPlayer(playerId);
      if (player) {
        room.gameState.isGameOver = true;
        room.gameState.winner = player.color === 'red' ? 'black' : 'red';
        room.broadcast({
          type: 'gameOver',
          data: {
            winner: room.gameState.winner,
            reason: 'resign',
            resignedPlayer: playerId
          }
        });
      }
      break;

    case 'requestDraw':
      room.broadcast({
        type: 'drawRequest',
        data: { playerId }
      }, playerId);
      break;

    case 'respondDraw':
      if (payload.accept) {
        room.gameState.isGameOver = true;
        room.broadcast({
          type: 'gameOver',
          data: {
            winner: null,
            reason: 'draw'
          }
        });
      } else {
        room.broadcast({
          type: 'drawRejected',
          data: { playerId }
        });
      }
      break;

    case 'chat':
      room.broadcast({
        type: 'chat',
        data: {
          playerId,
          message: payload.message,
          timestamp: Date.now()
        }
      });
      break;

    default:
      ws.send(JSON.stringify({ type: 'error', message: '未知消息类型' }));
  }
}

module.exports = { handleChessConnection };
