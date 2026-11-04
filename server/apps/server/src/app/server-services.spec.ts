import { Test, TestingModule } from '@nestjs/testing';
import { BadRequestException, ForbiddenException, NotFoundException } from '@nestjs/common';
import { getModelToken } from '@nestjs/mongoose';
import { getRedisConnectionToken } from '@nestjs-modules/ioredis';
import { EventEmitter2 } from '@nestjs/event-emitter';

jest.mock('minio', () => ({
  Client: jest.fn(),
}));

jest.mock('@nestjs/event-emitter', () => {
  class MockEventEmitter2 {
    emit = jest.fn();
    emitAsync = jest.fn();
  }
  return {
    EventEmitter2: MockEventEmitter2,
    OnEvent: () => (target: unknown, propertyKey: string, descriptor: PropertyDescriptor) => descriptor,
  };
});

import { UserPlaylistsService, Playlist } from '@simple-music/playlists';
import { LocalSongService, SongMetricsService, SongService } from '@simple-music/song-management';
import { CategoriesService } from '@simple-music/categories';
import { StorageService } from '@simple-music/minio';
import { UserService } from '@simple-music/user';

interface MockPlaylistModel {
  findById: jest.Mock;
  find: jest.Mock;
  deleteOne: jest.Mock;
  updateMany: jest.Mock;
  create: jest.Mock;
}

interface MockSongModel {
  findById: jest.Mock;
  find: jest.Mock;
  deleteOne: jest.Mock;
  updateOne: jest.Mock;
  exists: jest.Mock;
}

type MockSongModelConstructor = jest.Mock & MockSongModel;

describe('Server Services Unit Tests', () => {
  let userPlaylistsService: UserPlaylistsService;
  let localSongService: LocalSongService;

  const createMockPlaylist = () => ({
    _id: { toString: () => 'playlist_1' },
    userId: { toString: () => 'user_123' },
    name: 'Old Name',
    songIds: [] as string[],
    save: jest.fn().mockResolvedValue(true),
  });

  const createMockSongDoc = () => {
    const doc = {
      _id: { toString: () => 'song_1' },
      authorId: { toString: () => 'user_123' },
      song: 'audio_file.mp3',
      cover: 'cover_file.jpg',
      categoryIds: [{ toString: () => 'cat_1' }],
      createdAt: new Date(),
      save: jest.fn(),
    };
    doc.save.mockResolvedValue(doc);
    return doc;
  };

  let mockPlaylistModel: MockPlaylistModel;
  let mockSongModel: MockSongModelConstructor;

  const mockCategoriesService = {
    areCategoriesValid: jest.fn(),
  };

  const mockStorageService = {
    uploadFile: jest.fn(),
    deleteFile: jest.fn(),
  };

  const mockSongMetricsService = {
    initSongMetrics: jest.fn(),
    cleanupSongMetrics: jest.fn(),
    updateCategoryRankings: jest.fn(),
  };

  const mockSongService = {
    isSongValid: jest.fn(),
    fetchSongDocsAndMap: jest.fn(),
  };

  const mockUserService = {
    findById: jest.fn(),
  };

  const mockRedis = {
    get: jest.fn(),
    set: jest.fn(),
  };

  const mockEventEmitter = {
    emit: jest.fn(),
  };

  beforeEach(async () => {
    mockPlaylistModel = {
      findById: jest.fn(),
      find: jest.fn(),
      deleteOne: jest.fn(),
      updateMany: jest.fn(),
      create: jest.fn(),
    };

    const songDoc = createMockSongDoc();
    mockSongModel = Object.assign(
      jest.fn().mockImplementation(() => songDoc),
      {
        findById: jest.fn(),
        find: jest.fn(),
        deleteOne: jest.fn(),
        updateOne: jest.fn(),
        exists: jest.fn(),
      }
    ) as MockSongModelConstructor;

    const module: TestingModule = await Test.createTestingModule({
      providers: [
        UserPlaylistsService,
        LocalSongService,
        { provide: getModelToken(Playlist.name), useValue: mockPlaylistModel },
        { provide: getModelToken('Song'), useValue: mockSongModel },
        { provide: CategoriesService, useValue: mockCategoriesService },
        { provide: StorageService, useValue: mockStorageService },
        { provide: SongMetricsService, useValue: mockSongMetricsService },
        { provide: SongService, useValue: mockSongService },
        { provide: UserService, useValue: mockUserService },
        { provide: getRedisConnectionToken(), useValue: mockRedis },
        { provide: EventEmitter2, useValue: mockEventEmitter },
      ],
    }).compile();

    userPlaylistsService = module.get<UserPlaylistsService>(UserPlaylistsService);
    localSongService = module.get<LocalSongService>(LocalSongService);
  });

  afterEach(() => {
    jest.clearAllMocks();
  });

  describe('UserPlaylistsService - Управління плейлистами', () => {
    it('успішно змінює назву плейлиста, якщо користувач є власником', async () => {
      const playlist = createMockPlaylist();
      mockPlaylistModel.findById.mockReturnValue({
        exec: jest.fn().mockResolvedValue(playlist),
      } as unknown);

      await userPlaylistsService.updatePlaylistName('playlist_1', 'My New Vibes', 'user_123');

      expect(playlist.name).toBe('My New Vibes');
      expect(playlist.save).toHaveBeenCalled();
    });

    it('кидає ForbiddenException при спробі змінити чужий плейлист', async () => {
      const foreignPlaylist = createMockPlaylist();
      foreignPlaylist.userId.toString = () => 'user_999';

      mockPlaylistModel.findById.mockReturnValue({
        exec: jest.fn().mockResolvedValue(foreignPlaylist),
      } as unknown);

      await expect(
        userPlaylistsService.updatePlaylistName('playlist_1', 'Hacked', 'user_123')
      ).rejects.toThrow(ForbiddenException);

      expect(foreignPlaylist.save).not.toHaveBeenCalled();
    });

    it('кидає NotFoundException якщо плейлист не знайдено', async () => {
      mockPlaylistModel.findById.mockReturnValue({
        exec: jest.fn().mockResolvedValue(null),
      } as unknown);

      await expect(
        userPlaylistsService.updatePlaylistName('invalid_id', 'New Name', 'user_123')
      ).rejects.toThrow(NotFoundException);
    });

    it('успішно додає існуючу пісню до плейлиста', async () => {
      const playlist = createMockPlaylist();
      mockPlaylistModel.findById.mockReturnValue({
        exec: jest.fn().mockResolvedValue(playlist),
      } as unknown);

      mockSongService.isSongValid.mockResolvedValue(true);

      await userPlaylistsService.addSongToPlaylist('playlist_1', 'song_1', 'user_123');

      expect(mockSongService.isSongValid).toHaveBeenCalledWith('song_1');
      expect(playlist.save).toHaveBeenCalled();
      expect(playlist.songIds).toContain('song_1');
    });

    it('кидає BadRequestException при додаванні неіснуючої пісні', async () => {
      const playlist = createMockPlaylist();
      mockPlaylistModel.findById.mockReturnValue({
        exec: jest.fn().mockResolvedValue(playlist),
      } as unknown);

      mockSongService.isSongValid.mockResolvedValue(false);

      await expect(
        userPlaylistsService.addSongToPlaylist('playlist_1', 'invalid_song', 'user_123')
      ).rejects.toThrow(BadRequestException);
    });
  });

  describe('LocalSongService - Управління локальними піснями', () => {
    it('успішно створює пісню та призначає існуючі категорії', async () => {
      const cat1 = '507f1f77bcf86cd799439011';
      mockCategoriesService.areCategoriesValid.mockResolvedValue(true);
      mockStorageService.uploadFile.mockResolvedValue({ filename: 'minio_url_success' });

      const result = await localSongService.createLocalSong('user_123', {
        title: 'My Song',
        categoryIds: [cat1],
      });

      expect(mockCategoriesService.areCategoriesValid).toHaveBeenCalledWith([cat1]);
      expect(mockSongMetricsService.initSongMetrics).toHaveBeenCalled();
      expect(result).toHaveProperty('id', 'song_1');
    });

    it('кидає BadRequestException при вказанні неіснуючих категорій', async () => {
      mockCategoriesService.areCategoriesValid.mockResolvedValue(false);

      await expect(
        localSongService.createLocalSong('user_123', {
          title: 'My Song',
          categoryIds: ['invalid_cat_id'],
        })
      ).rejects.toThrow(BadRequestException);
    });

    it('успішно видаляє пісню, очищує файли зі сховища та метрики', async () => {
      const songDoc = createMockSongDoc();
      mockStorageService.deleteFile.mockResolvedValue(true);

      mockSongModel.findById.mockReturnValue({
        lean: jest.fn().mockReturnValue({
          exec: jest.fn().mockResolvedValue(songDoc),
        }),
      } as unknown);

      mockSongModel.deleteOne.mockReturnValue({
        exec: jest.fn().mockResolvedValue({ deletedCount: 1 })
      } as unknown);

      await localSongService.deleteLocalSong('song_1', 'user_123');

      expect(mockStorageService.deleteFile).toHaveBeenCalledWith('audio_file.mp3');
      expect(mockStorageService.deleteFile).toHaveBeenCalledWith('cover_file.jpg');
      expect(mockSongModel.deleteOne).toHaveBeenCalledWith({ _id: 'song_1' });
      expect(mockSongMetricsService.cleanupSongMetrics).toHaveBeenCalledWith('song_1', 'user_123', ['cat_1']);
      expect(mockEventEmitter.emit).toHaveBeenCalledWith('song.deleted', { songId: 'song_1' });
    });

    it('кидає ForbiddenException при спробі видалити чужу пісню', async () => {
      const foreignSongDoc = createMockSongDoc();
      foreignSongDoc.authorId.toString = () => 'user_999';

      mockSongModel.findById.mockReturnValue({
        lean: jest.fn().mockReturnValue({
          exec: jest.fn().mockResolvedValue(foreignSongDoc),
        }),
      } as unknown);

      await expect(
        localSongService.deleteLocalSong('song_1', 'user_123')
      ).rejects.toThrow(ForbiddenException);

      expect(mockStorageService.deleteFile).not.toHaveBeenCalled();
      expect(mockSongModel.deleteOne).not.toHaveBeenCalled();
    });
  });
});
